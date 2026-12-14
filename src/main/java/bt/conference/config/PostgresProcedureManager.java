package bt.conference.config;

import com.fierhub.database.utils.DbParameters;
import com.fierhub.database.utils.ProcedureManager;
import com.fierhub.model.DatabaseProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.sql.Array;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * PostgreSQL-aware {@link ProcedureManager} replacement.
 * <p>
 * The library's default {@link ProcedureManager} passes {@code databaseProperties.getDatabase()}
 * to {@code SimpleJdbcCall.withCatalogName(...)}, which causes PostgreSQL to fail with
 * {@code ERROR: schema "<db>" does not exist}, and does not fetch PostgreSQL {@code INOUT refcursor}
 * parameters inside a transaction. This implementation invokes {@code public.<procedure>} via
 * {@code CALL} inside a {@link TransactionTemplate} transaction and fetches all returned
 * {@code refcursor} results into {@code #result-set-1}, {@code #result-set-2}, etc.
 * Falls back to {@link ProcedureManager} when running against non-PostgreSQL databases.
 */
@Primary
@Component
public class PostgresProcedureManager extends ProcedureManager {

    private static final Logger logger = LoggerFactory.getLogger(PostgresProcedureManager.class);
    private static final Pattern SAFE_IDENTIFIER = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]*$");

    private final JdbcTemplate pgJdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final DatabaseProperties pgDatabaseProperties;
    private final ConcurrentHashMap<String, ProcMetadata> procMetadataCache = new ConcurrentHashMap<>();
    private volatile Boolean postgresDatabase;

    public PostgresProcedureManager(
            JdbcTemplate jdbcTemplate,
            TransactionTemplate transactionTemplate,
            DatabaseProperties databaseProperties
    ) {
        this.pgJdbcTemplate = jdbcTemplate;
        this.transactionTemplate = transactionTemplate;
        this.pgDatabaseProperties = databaseProperties;
    }

    @Override
    public Map<String, Object> executeProcedure(String procedureName, List<DbParameters> sqlParams) throws Exception {
        if (!isPostgreSql()) {
            return super.executeProcedure(procedureName, sqlParams);
        }
        return executePostgresProcedure(procedureName, sqlParams != null ? sqlParams : List.of());
    }

    @Override
    public Map<String, Object> execute(String procedureName, DbParameters... sqlParams) throws Exception {
        if (!isPostgreSql()) {
            return super.execute(procedureName, sqlParams);
        }
        List<DbParameters> paramList = sqlParams != null ? Arrays.asList(sqlParams) : List.of();
        return executePostgresProcedure(procedureName, paramList);
    }

    private boolean isPostgreSql() {
        Boolean cached = postgresDatabase;
        if (cached != null) {
            return cached;
        }
        boolean detected = false;
        String url = pgDatabaseProperties != null ? pgDatabaseProperties.getUrl() : null;
        if (url != null && url.toLowerCase(Locale.ROOT).startsWith("jdbc:postgresql:")) {
            detected = true;
        } else if (pgJdbcTemplate != null && pgJdbcTemplate.getDataSource() != null) {
            DataSource ds = pgJdbcTemplate.getDataSource();
            try (Connection conn = ds.getConnection()) {
                String productName = conn.getMetaData().getDatabaseProductName();
                detected = productName != null && productName.toLowerCase(Locale.ROOT).contains("postgres");
            } catch (SQLException ex) {
                logger.warn("Unable to inspect database product name, assuming non-PostgreSQL: {}", ex.getMessage());
            }
        }
        postgresDatabase = detected;
        return detected;
    }

    private Map<String, Object> executePostgresProcedure(String procedureName, List<DbParameters> sqlParams) {
        if (procedureName == null || procedureName.isBlank()) {
            throw new IllegalArgumentException("Procedure name cannot be null or blank");
        }

        String schema = "public";
        String procName = procedureName.trim();
        int dotIdx = procName.indexOf('.');
        if (dotIdx > 0) {
            schema = procName.substring(0, dotIdx).trim();
            procName = procName.substring(dotIdx + 1).trim();
        }
        validateIdentifier(schema, "schema");
        validateIdentifier(procName, "procedure");

        String cacheKey = schema + "." + procName;
        String finalSchema = schema;
        String finalProcName = procName;
        ProcMetadata metadata = procMetadataCache.computeIfAbsent(
                cacheKey, k -> loadProcMetadata(finalSchema, finalProcName));

        Map<String, DbParameters> paramLookup = buildParamLookup(sqlParams);

        try {
            return transactionTemplate.execute(status ->
                    pgJdbcTemplate.execute((ConnectionCallback<Map<String, Object>>) conn ->
                            invokeProcedureOnConnection(conn, finalSchema, finalProcName, metadata, paramLookup)));
        } catch (Exception ex) {
            throw new RuntimeException("Failed to execute procedure: " + procedureName, ex);
        }
    }

    private Map<String, Object> invokeProcedureOnConnection(
            Connection conn,
            String schema,
            String procName,
            ProcMetadata metadata,
            Map<String, DbParameters> paramLookup
    ) throws SQLException {
        List<ProcParam> params = metadata.params();
        String placeholders = String.join(", ", Collections.nCopies(params.size(), "?"));
        String sql = metadata.isProcedure()
                ? "CALL \"" + schema + "\".\"" + procName + "\"(" + placeholders + ")"
                : "SELECT * FROM \"" + schema + "\".\"" + procName + "\"(" + placeholders + ")";

        List<CursorRef> cursorsToFetch = new ArrayList<>();
        List<OutParam> outParamsToRead = new ArrayList<>();

        try (CallableStatement cs = conn.prepareCall(sql)) {
            for (int i = 0; i < params.size(); i++) {
                int pos = i + 1;
                ProcParam param = params.get(i);
                String mode = param.mode();
                boolean isRefCursor = "refcursor".equalsIgnoreCase(param.pgType());

                if (isRefCursor) {
                    String cursorName = (param.name() != null && !param.name().isBlank())
                            ? param.name()
                            : "cur_result_" + pos;
                    validateIdentifier(cursorName, "cursor");

                    if ("o".equals(mode)) {
                        cs.registerOutParameter(pos, Types.REF_CURSOR);
                    } else {
                        cs.setObject(pos, cursorName, Types.OTHER);
                    }
                    cursorsToFetch.add(new CursorRef(pos, mode, cursorName));
                } else if ("o".equals(mode)) {
                    cs.registerOutParameter(pos, mapPgTypeToSqlType(param.pgType()));
                    outParamsToRead.add(new OutParam(pos, param.name()));
                } else {
                    DbParameters matched = findMatchingParam(paramLookup, param.name());
                    int sqlType = matched != null ? matched.type : mapPgTypeToSqlType(param.pgType());
                    Object val = matched != null ? matched.value : null;

                    if (val == null) {
                        cs.setNull(pos, sqlType);
                    } else {
                        cs.setObject(pos, convertParamValue(val, param.pgType()), sqlType);
                    }
                    if ("b".equals(mode)) {
                        cs.registerOutParameter(pos, sqlType);
                        outParamsToRead.add(new OutParam(pos, param.name()));
                    }
                }
            }

            cs.execute();

            Map<String, Object> result = new LinkedHashMap<>();
            int rsIndex = 1;
            for (CursorRef cursor : cursorsToFetch) {
                if ("o".equals(cursor.mode())) {
                    try (ResultSet rs = (ResultSet) cs.getObject(cursor.position())) {
                        result.put("#result-set-" + rsIndex, readResultSet(rs));
                    }
                } else {
                    String cursorName = cursor.cursorName();
                    validateIdentifier(cursorName, "cursor");
                    List<Map<String, Object>> rows = fetchCursorRows(conn, cursorName);
                    result.put("#result-set-" + rsIndex, rows);
                }
                rsIndex++;
            }

            for (OutParam outParam : outParamsToRead) {
                result.put(outParam.name(), cs.getObject(outParam.position()));
            }

            return result;
        }
    }

    private List<Map<String, Object>> fetchCursorRows(Connection conn, String cursorName) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("FETCH ALL FROM \"" + cursorName + "\"")) {
            List<Map<String, Object>> rows = readResultSet(rs);
            try (Statement closeSt = conn.createStatement()) {
                closeSt.execute("CLOSE \"" + cursorName + "\"");
            } catch (SQLException ignored) {
                // Cursor auto-closes at transaction end if already closed
            }
            return rows;
        }
    }

    private List<Map<String, Object>> readResultSet(ResultSet rs) throws SQLException {
        if (rs == null) {
            return List.of();
        }
        ResultSetMetaData md = rs.getMetaData();
        int colCount = md.getColumnCount();
        List<Map<String, Object>> rows = new ArrayList<>();
        while (rs.next()) {
            Map<String, Object> row = new LinkedHashMap<>(colCount);
            for (int c = 1; c <= colCount; c++) {
                row.put(md.getColumnLabel(c), rs.getObject(c));
            }
            rows.add(row);
        }
        return rows;
    }

    private ProcMetadata loadProcMetadata(String schema, String procName) {
        String metaSql = """
                SELECT
                    p.prokind::text AS prokind,
                    p.proargnames AS proargnames,
                    p.proargmodes::text[] AS proargmodes,
                    ARRAY(
                        SELECT t.typname::text
                        FROM unnest(COALESCE(p.proallargtypes, p.proargtypes::oid[])) WITH ORDINALITY AS u(oid, ord)
                        JOIN pg_type t ON t.oid = u.oid
                        ORDER BY u.ord
                    ) AS arg_types
                FROM pg_proc p
                JOIN pg_namespace n ON p.pronamespace = n.oid
                WHERE n.nspname = ? AND p.proname = ?
                ORDER BY array_length(COALESCE(p.proallargtypes, p.proargtypes::oid[]), 1) DESC NULLS LAST
                LIMIT 1
                """;

        ProcMetadata metadata = pgJdbcTemplate.query(metaSql, rs -> {
            if (!rs.next()) {
                return null;
            }
            String prokind = rs.getString("prokind");
            String[] names = toStringArray(rs.getArray("proargnames"));
            String[] modes = toStringArray(rs.getArray("proargmodes"));
            String[] types = toStringArray(rs.getArray("arg_types"));

            int count = types != null ? types.length : (names != null ? names.length : 0);
            List<ProcParam> params = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                String name = (names != null && i < names.length && names[i] != null) ? names[i] : "arg" + (i + 1);
                String mode = (modes != null && i < modes.length && modes[i] != null) ? modes[i] : "i";
                String type = (types != null && i < types.length && types[i] != null) ? types[i] : "varchar";
                params.add(new ProcParam(name, mode, type));
            }
            return new ProcMetadata("p".equalsIgnoreCase(prokind), params);
        }, schema, procName);

        if (metadata == null) {
            throw new IllegalStateException("PostgreSQL procedure not found: " + schema + "." + procName);
        }
        return metadata;
    }

    private static String[] toStringArray(Array sqlArray) throws SQLException {
        if (sqlArray == null) {
            return null;
        }
        Object raw = sqlArray.getArray();
        if (raw instanceof String[] strArr) {
            return strArr;
        }
        if (raw instanceof Object[] objArr) {
            String[] out = new String[objArr.length];
            for (int i = 0; i < objArr.length; i++) {
                out[i] = objArr[i] != null ? objArr[i].toString() : null;
            }
            return out;
        }
        return null;
    }

    private static Map<String, DbParameters> buildParamLookup(List<DbParameters> sqlParams) {
        Map<String, DbParameters> lookup = new HashMap<>();
        for (DbParameters p : sqlParams) {
            if (p == null || p.parameter == null) {
                continue;
            }
            String key = p.parameter.trim().toLowerCase(Locale.ROOT);
            lookup.putIfAbsent(key, p);
            if (key.startsWith("_")) {
                String stripped = key.substring(1);
                lookup.putIfAbsent("p_" + stripped, p);
                lookup.putIfAbsent(stripped, p);
            } else if (key.startsWith("p_")) {
                String stripped = key.substring(2);
                lookup.putIfAbsent("_" + stripped, p);
                lookup.putIfAbsent(stripped, p);
            }
        }
        return lookup;
    }

    private static DbParameters findMatchingParam(Map<String, DbParameters> lookup, String pgParamName) {
        if (pgParamName == null) {
            return null;
        }
        String key = pgParamName.trim().toLowerCase(Locale.ROOT);
        DbParameters exact = lookup.get(key);
        if (exact != null) {
            return exact;
        }
        if (key.startsWith("p_")) {
            return lookup.get(key.substring(2));
        }
        if (key.startsWith("_")) {
            return lookup.get(key.substring(1));
        }
        return null;
    }

    private static Object convertParamValue(Object val, String pgType) {
        if (val instanceof String str && ("int8".equals(pgType) || "bigint".equals(pgType))) {
            return Long.parseLong(str.trim());
        }
        if (val instanceof String str && ("int4".equals(pgType) || "integer".equals(pgType))) {
            return Integer.parseInt(str.trim());
        }
        return val;
    }

    private static int mapPgTypeToSqlType(String pgType) {
        if (pgType == null) {
            return Types.VARCHAR;
        }
        return switch (pgType.toLowerCase(Locale.ROOT)) {
            case "int8", "bigint" -> Types.BIGINT;
            case "int4", "int2", "integer", "smallint" -> Types.INTEGER;
            case "bool", "boolean" -> Types.BOOLEAN;
            case "timestamp", "timestamptz" -> Types.TIMESTAMP;
            case "date" -> Types.DATE;
            case "numeric", "decimal" -> Types.NUMERIC;
            case "refcursor" -> Types.OTHER;
            default -> Types.VARCHAR;
        };
    }

    private static void validateIdentifier(String identifier, String kind) {
        if (identifier == null || !SAFE_IDENTIFIER.matcher(identifier).matches()) {
            throw new IllegalArgumentException("Invalid SQL " + kind + " identifier: " + identifier);
        }
    }

    private record ProcParam(String name, String mode, String pgType) {}

    private record ProcMetadata(boolean isProcedure, List<ProcParam> params) {}

    private record CursorRef(int position, String mode, String cursorName) {}

    private record OutParam(int position, String name) {}
}
