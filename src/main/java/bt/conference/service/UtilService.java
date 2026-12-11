package bt.conference.service;

import com.fasterxml.jackson.annotation.ObjectIdGenerators;
import org.bson.types.ObjectId;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Date;
import java.util.TimeZone;
import java.util.UUID;
import java.util.logging.Logger;

@Service
public class UtilService {
    private static final Logger logger = Logger.getLogger(UtilService.class.getName());

    public static Date toUtc(Date date) {
        // Get the instant in milliseconds
        long time = date.getTime();

        // Offset of default timezone in milliseconds
        TimeZone tz = TimeZone.getDefault();
        int offset = tz.getOffset(time);

        // Subtract offset to get UTC
        return new Date(time - offset);
    }

    public String generateMongoObjectId(String firstUserId, String secondUserId) {
        try {
            // Generate deterministic UUID
            String uuid = generateUUID(firstUserId, secondUserId);

            // SHA-1 hash of UUID
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] hash = sha1.digest(uuid.getBytes(StandardCharsets.UTF_8));

            // Take first 12 bytes
            byte[] objectIdBytes = new byte[12];
            System.arraycopy(hash, 0, objectIdBytes, 0, 12);

            return new ObjectId(objectIdBytes).toHexString();

        } catch (Exception e) {
            throw new RuntimeException("Failed to generate MongoDB ObjectId", e);
        }
    }

    public String generateUUID(String firstUserId, String secondUserId) {
        // Sort both IDs lexicographically
        String id1;
        String id2;

        if (firstUserId.compareTo(secondUserId) <= 0) {
            id1 = firstUserId;
            id2 = secondUserId;
        } else {
            id1 = secondUserId;
            id2 = firstUserId;
        }

        // Concatenate after sorting
        String value = id1 + id2;

        // Fixed namespace
        UUID namespace = UUID.fromString("6ba7b810-9dad-11d1-80b4-00c04fd430c8");

        // Deterministic UUID
        byte[] nameBytes = (namespace.toString() + value)
                .getBytes(StandardCharsets.UTF_8);

        UUID clientID = UUID.nameUUIDFromBytes(nameBytes);

        logger.info(clientID.toString());

        return clientID.toString();
    }

    public static long extractEmployeeId(String empCode, String employeeCodePrefix) throws Exception {
        if (empCode == null || empCode.trim().isEmpty())
            throw new RuntimeException("Invalid employee code");

        if (employeeCodePrefix != null && !employeeCodePrefix.trim().isEmpty()) {
            if (!empCode.toLowerCase().startsWith(employeeCodePrefix.toLowerCase())) {
                throw new RuntimeException("Here is a mismatch in the employee code. Please contact the admin.");
            }

            empCode = empCode.substring(employeeCodePrefix.length());
        }

        int employeeId;
        try {
            employeeId = Integer.parseInt(empCode);
        } catch (NumberFormatException e) {
            throw new RuntimeException("Could not parse employee ID from '" + empCode + "'.");
        }

        return employeeId;
    }
}
