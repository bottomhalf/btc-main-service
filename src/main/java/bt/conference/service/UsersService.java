package bt.conference.service;

import bt.conference.dto.*;
import bt.conference.entity.Calendars;
import bt.conference.entity.Login;
import bt.conference.entity.LoginDetail;
import bt.conference.entity.Organization;
import bt.conference.entity.OrganizationDepartment;
import bt.conference.entity.OrganizationEmployeeIdHistory;
import bt.conference.entity.OrganizationEmployeeIdPolicy;
import bt.conference.entity.OrganizationRole;
import bt.conference.entity.OrganizationUserRole;
import bt.conference.entity.OrganizationUserRoleId;
import bt.conference.entity.UserDetail;
import bt.conference.entity.Users;
import bt.conference.jpa.repository.CalendarsRepository;
import bt.conference.jpa.repository.LoginRepository;
import bt.conference.jpa.repository.OrganizationDepartmentRepository;
import bt.conference.jpa.repository.OrganizationEmployeeIdHistoryRepository;
import bt.conference.jpa.repository.OrganizationEmployeeIdPolicyRepository;
import bt.conference.jpa.repository.OrganizationRepository;
import bt.conference.jpa.repository.OrganizationRoleRepository;
import bt.conference.jpa.repository.OrganizationUserRoleRepository;
import bt.conference.jpa.repository.UsersJpaRepository;
import bt.conference.model.UsersSearchRequest;
import bt.conference.repository.UsersRepository;
import com.fierhub.database.service.DbManager;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class UsersService {

    private static final String DEFAULT_USER_CODE = "BOT";
    private static final Set<String> VALID_USER_STATUSES = Set.of("INVITED", "ACTIVE", "INACTIVE", "SUSPENDED", "LEFT");
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L}][\\p{L} .'-]*$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern MOBILE_PATTERN = Pattern.compile("^\\+?[0-9]{10,15}$");

    private final UsersRepository usersRepository;
    private final UsersJpaRepository usersJpaRepository;
    private final LoginRepository loginRepository;
    private final OrganizationRepository organizationRepository;
    private final OrganizationDepartmentRepository organizationDepartmentRepository;
    private final OrganizationRoleRepository organizationRoleRepository;
    private final OrganizationUserRoleRepository organizationUserRoleRepository;
    private final OrganizationEmployeeIdPolicyRepository employeeIdPolicyRepository;
    private final OrganizationEmployeeIdHistoryRepository employeeIdHistoryRepository;
    private final CalendarsRepository calendarsRepository;
    private final MongoTemplate mongoTemplate;
    private final DbManager dbManager;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final EmailService emailService;

    /**
     * Get all users with pagination (merged with PostgreSQL user & organization details)
     */
    public PagedResponse<Users> getAllUsers(int pageNumber, int pageSize) {
        int safePage = Math.max(1, pageNumber);
        int safeSize = Math.min(Math.max(1, pageSize), 100);

        Pageable pageable = PageRequest.of(
                safePage - 1,
                safeSize,
                Sort.by(Sort.Direction.ASC, "username")
        );

        Page<Users> page = usersRepository.findAll(pageable);
        if (page.isEmpty() && safePage == 1) {
            Page<Users> pgPage = usersJpaRepository.findAll(
                    PageRequest.of(safePage - 1, safeSize, Sort.by(Sort.Direction.DESC, "userId")));
            List<Users> pgContent = pgPage.getContent().stream()
                    .peek(this::populateFallbackIdentityFromPostgres)
                    .toList();
            return PagedResponse.of(pgContent, pgPage.getTotalElements(), safePage, safeSize);
        }

        List<Users> enriched = enrichUsersFromPostgres(page.getContent());
        return PagedResponse.of(enriched, page.getTotalElements(), safePage, safeSize);
    }

    /**
     * Search users by username, email, firstName, lastName
     */
    public PagedResponse<Users> searchUsers(UsersSearchRequest request) {

        String searchTerm = request.getSearchTerm();
        int pageNumber = Math.max(1, request.getPageNumber());
        int pageSize = Math.min(Math.max(1, request.getPageSize()), 100);
        int skip = (pageNumber - 1) * pageSize;

        // Build sort
        Sort.Direction direction = "DESC".equalsIgnoreCase(request.getSortDirection())
                ? Sort.Direction.DESC
                : Sort.Direction.ASC;
        Sort sort = Sort.by(direction, request.getSortBy());

        Query query = new Query();

        // Add search criteria if term provided
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            String pattern = searchTerm.trim();

            Criteria searchCriteria = new Criteria().orOperator(
                    Criteria.where("username").regex(pattern, "i"),
                    Criteria.where("email").regex(pattern, "i"),
                    Criteria.where("firstName").regex(pattern, "i"),
                    Criteria.where("lastName").regex(pattern, "i")
            );

            query.addCriteria(searchCriteria);
        }

        // Count total
        long totalRecords = mongoTemplate.count(query, Users.class);

        log.info("Search term: '{}', Total records: {}", searchTerm, totalRecords);

        // Add sorting and pagination
        query.with(sort);
        query.skip(skip);
        query.limit(pageSize);

        // Execute & enrich
        List<Users> users = enrichUsersFromPostgres(mongoTemplate.find(query, Users.class));

        return PagedResponse.of(
                users,
                totalRecords,
                pageNumber,
                pageSize
        );
    }

    /**
     * Search users with simple parameters
     */
    public PagedResponse<Users> searchUsers(
            String searchTerm,
            int pageNumber,
            int pageSize
    ) {
        UsersSearchRequest request = new UsersSearchRequest();
        request.setSearchTerm(searchTerm);
        request.setPageNumber(pageNumber);
        request.setPageSize(pageSize);

        return searchUsers(request);
    }

    /**
     * Search only active users
     */
    public PagedResponse<Users> searchActiveUsers(
            String searchTerm,
            int pageNumber,
            int pageSize
    ) {
        int skip = (pageNumber - 1) * pageSize;

        Query query = new Query();

        // Only active users
        query.addCriteria(Criteria.where("status").is("ACTIVE"));

        // Add search criteria
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            String pattern = searchTerm.trim();

            Criteria searchCriteria = new Criteria().orOperator(
                    Criteria.where("username").regex(pattern, "i"),
                    Criteria.where("email").regex(pattern, "i"),
                    Criteria.where("firstName").regex(pattern, "i"),
                    Criteria.where("lastName").regex(pattern, "i")
            );

            query.addCriteria(searchCriteria);
        }

        long totalRecords = mongoTemplate.count(query, Users.class);

        query.with(Sort.by(Sort.Direction.ASC, "username"));
        query.skip(skip);
        query.limit(pageSize);

        List<Users> users = enrichUsersFromPostgres(mongoTemplate.find(query, Users.class));

        return PagedResponse.of(
                users,
                totalRecords,
                pageNumber,
                pageSize
        );
    }

    /**
     * Search users excluding a specific user (useful for chat)
     */
    public PagedResponse<Users> searchUsersExcluding(
            String excludeUserId,
            String searchTerm,
            int pageNumber,
            int pageSize
    ) {
        int safePage = Math.max(1, pageNumber);
        int safeSize = Math.min(Math.max(1, pageSize), 100);
        int skip = (safePage - 1) * safeSize;

        Query query = new Query();

        // Exclude specific user
        query.addCriteria(Criteria.where("id").ne(excludeUserId));

        // Only active users
        query.addCriteria(Criteria.where("status").is("ACTIVE"));

        // Add search criteria
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            String pattern = searchTerm.trim();

            Criteria searchCriteria = new Criteria().orOperator(
                    Criteria.where("username").regex(pattern, "i"),
                    Criteria.where("email").regex(pattern, "i"),
                    Criteria.where("firstName").regex(pattern, "i"),
                    Criteria.where("lastName").regex(pattern, "i")
            );

            query.addCriteria(searchCriteria);
        }

        long totalRecords = mongoTemplate.count(query, Users.class);

        query.with(Sort.by(Sort.Direction.ASC, "username"));
        query.skip(skip);
        query.limit(safeSize);

        List<Users> users = enrichUsersFromPostgres(mongoTemplate.find(query, Users.class));

        return PagedResponse.of(
                users,
                totalRecords,
                safePage,
                safeSize
        );
    }

    /**
     * Get user by ID
     */
    public Optional<Users> getUserById(String id) {
        return usersRepository.findById(id).map(this::enrichUserFromPostgres);
    }

    /**
     * Get user by userId (supports Mongo employeeCode/id or numeric PostgreSQL userId)
     */
    public Optional<Users> getUserByUserId(String odUserId) {
        Optional<Users> mongoUser = usersRepository.findById(odUserId);
        if (mongoUser.isPresent()) {
            return mongoUser.map(this::enrichUserFromPostgres);
        }
        if (odUserId != null && odUserId.trim().chars().allMatch(Character::isDigit) && !odUserId.trim().isEmpty()) {
            try {
                long numericId = Long.parseLong(odUserId.trim());
                return usersJpaRepository.findById(numericId).map(pg -> {
                    populateFallbackIdentityFromPostgres(pg);
                    return pg;
                });
            } catch (NumberFormatException ignored) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /**
     * Get user by email
     */
    public Optional<Users> getUserByEmail(String email) {
        return usersRepository.findByEmail(email).map(this::enrichUserFromPostgres);
    }

    private Users enrichUserFromPostgres(Users mongoUser) {
        if (mongoUser == null) {
            return null;
        }
        return enrichUsersFromPostgres(List.of(mongoUser)).get(0);
    }

    private List<Users> enrichUsersFromPostgres(List<Users> mongoUsers) {
        if (mongoUsers == null || mongoUsers.isEmpty()) {
            return mongoUsers == null ? List.of() : mongoUsers;
        }

        Set<String> employeeCodes = new HashSet<>();
        Set<String> emails = new HashSet<>();
        Set<Long> numericIds = new HashSet<>();

        for (Users user : mongoUsers) {
            if (user.getId() != null && !user.getId().trim().isEmpty()) {
                employeeCodes.add(user.getId().trim().toUpperCase(Locale.ROOT));
                long extracted = extractNumericUserId(user.getId());
                if (extracted > 0) {
                    numericIds.add(extracted);
                }
            }
            if (user.getEmail() != null && !user.getEmail().trim().isEmpty()) {
                emails.add(user.getEmail().trim().toLowerCase(Locale.ROOT));
            }
        }

        if (employeeCodes.isEmpty() && emails.isEmpty() && numericIds.isEmpty()) {
            return mongoUsers;
        }

        List<Users> pgUsers = usersJpaRepository.findAllMatchingForEnrichment(
                employeeCodes.isEmpty() ? List.of("__NONE__") : employeeCodes,
                emails.isEmpty() ? List.of("__none__") : emails,
                numericIds.isEmpty() ? List.of(-1L) : numericIds
        );

        Map<String, Users> byEmployeeCode = new HashMap<>();
        Map<String, Users> byEmail = new HashMap<>();
        Map<Long, Users> byUserId = new HashMap<>();
        for (Users pg : pgUsers) {
            if (pg.getEmployeeCode() != null && !pg.getEmployeeCode().trim().isEmpty()) {
                byEmployeeCode.putIfAbsent(pg.getEmployeeCode().trim().toUpperCase(Locale.ROOT), pg);
            }
            if (pg.getEmail() != null && !pg.getEmail().trim().isEmpty()) {
                byEmail.putIfAbsent(pg.getEmail().trim().toLowerCase(Locale.ROOT), pg);
            }
            if (pg.getUserId() != null) {
                byUserId.putIfAbsent(pg.getUserId(), pg);
            }
        }

        for (Users mongo : mongoUsers) {
            Users matched = null;
            if (mongo.getId() != null && !mongo.getId().trim().isEmpty()) {
                matched = byEmployeeCode.get(mongo.getId().trim().toUpperCase(Locale.ROOT));
            }
            if (matched == null && mongo.getEmail() != null && !mongo.getEmail().trim().isEmpty()) {
                matched = byEmail.get(mongo.getEmail().trim().toLowerCase(Locale.ROOT));
            }
            if (matched == null && mongo.getId() != null) {
                long extracted = extractNumericUserId(mongo.getId());
                if (extracted > 0) {
                    matched = byUserId.get(extracted);
                }
            }
            if (matched != null) {
                mergePostgresFields(mongo, matched);
            }
        }

        return mongoUsers;
    }

    private void mergePostgresFields(Users target, Users pg) {
        target.setUserId(pg.getUserId());
        target.setOrganizationId(pg.getOrganizationId());
        target.setEmployeeCode(pg.getEmployeeCode());
        target.setFatherName(pg.getFatherName());
        target.setMotherName(pg.getMotherName());
        target.setMobile(pg.getMobile());
        target.setAlternateNumber(pg.getAlternateNumber());
        target.setAddress(pg.getAddress());
        target.setCity(pg.getCity());
        target.setPinCode(pg.getPinCode());
        target.setState(pg.getState());
        target.setCountry(pg.getCountry());
        target.setRoleId(pg.getRoleId());
        target.setDesignation(pg.getDesignation());
        target.setDepartmentId(pg.getDepartmentId());
        target.setReportingManagerId(pg.getReportingManagerId());
        target.setJoiningDate(pg.getJoiningDate());
        target.setEmploymentType(pg.getEmploymentType());
        target.setIsOrganizationAdmin(pg.getIsOrganizationAdmin());
        target.setDateOfBirth(pg.getDateOfBirth());
        target.setGender(pg.getGender());
        target.setMaritalStatus(pg.getMaritalStatus());
        target.setReligionId(pg.getReligionId());
        target.setNationality(pg.getNationality());
        target.setIsActive(pg.getIsActive());
        target.setImageURL(pg.getImageURL());
        target.setCreatedBy(pg.getCreatedBy());
        target.setUpdatedBy(pg.getUpdatedBy());
        target.setCreatedOn(pg.getCreatedOn());
        target.setUpdatedOn(pg.getUpdatedOn());
        target.setDeletedAt(pg.getDeletedAt());
        if ((target.getAvatarUrl() == null || target.getAvatarUrl().isEmpty()) && pg.getImageURL() != null) {
            target.setAvatarUrl(pg.getImageURL());
        }
        if ((target.getStatus() == null || target.getStatus().isEmpty()) && pg.getStatus() != null) {
            target.setStatus(pg.getStatus());
        }
    }

    private void populateFallbackIdentityFromPostgres(Users pg) {
        if (pg.getId() == null) {
            pg.setId(pg.getEmployeeCode() != null && !pg.getEmployeeCode().isBlank()
                    ? pg.getEmployeeCode()
                    : String.format("%s%05d", DEFAULT_USER_CODE, pg.getUserId() != null ? pg.getUserId() : 0L));
        }
        if (pg.getAvatarUrl() == null) {
            pg.setAvatarUrl(pg.getImageURL() != null ? pg.getImageURL() : "");
        }
        if (pg.getUsername() == null && pg.getFirstName() != null) {
            pg.setUsername(pg.getFirstName() + (pg.getLastName() != null ? "_" + pg.getLastName() : ""));
        }
    }

    /**
     * Helper method to build PagedResponse from Page
     */
    private PagedResponse<Users> buildResponse(Page<Users> page, int pageNumber, int pageSize) {
        return PagedResponse.of(
                page.getContent(),
                page.getTotalElements(),
                pageNumber,
                pageSize
        );
    }

    /**
     * Register a new user under an organization across PostgreSQL (users, login,
     * departments, employee ID history, user roles, calendar) and MongoDB (users).
     * Always ignores any incoming userId/id/employeeCode, generates userId via
     * PostgreSQL identity, generates employeeCode from organization_employee_id_policies
     * (prefix + zero-padded userId matching prefixLength/numericLength/totalLength),
     * and publishes an onboarding email to Kafka.
     */
    public Users registerUser(RegisterUserRequest request) throws Exception {
        ValidatedRegistration registration = validateRegistration(request);

        Timestamp timestamp = new Timestamp(System.currentTimeMillis());
        LocalDateTime nowLocal = timestamp.toLocalDateTime();
        Instant now = Instant.now();
        OffsetDateTime nowUtc = OffsetDateTime.now(ZoneOffset.UTC);
        Date nowDate = Date.from(now);

        AtomicReference<String> savedMongoIdRef = new AtomicReference<>();

        try {
            Users registeredUser = transactionTemplate.execute(status -> {
                Organization organization = organizationRepository
                        .findByOrganizationIdAndDeletedAtIsNull(registration.organizationId())
                        .orElseThrow(() -> new IllegalArgumentException(
                                "Organization not found with id: " + registration.organizationId()));
                if ("DELETED".equalsIgnoreCase(organization.getStatus())) {
                    throw new IllegalArgumentException(
                            "Organization is deleted: " + registration.organizationId());
                }

                ensureNoDuplicateUserForRegistration(registration);

                long resolvedDepartmentId = resolveDepartmentId(
                        registration.organizationId(),
                        registration.departmentId(),
                        registration.department(),
                        nowUtc
                );

                if (registration.reportingManagerId() != null) {
                    Users manager = usersJpaRepository.findById(registration.reportingManagerId())
                            .orElseThrow(() -> new IllegalArgumentException(
                                    "Reporting manager not found with userId: " + registration.reportingManagerId()));
                    if (manager.getOrganizationId() != null
                            && !manager.getOrganizationId().equals(registration.organizationId())) {
                        throw new IllegalArgumentException(
                                "Reporting manager does not belong to organizationId: " + registration.organizationId());
                    }
                }

                Users pgUser = new Users();
                applyUserFields(pgUser, registration, resolvedDepartmentId, null, nowLocal, true);
                pgUser = usersJpaRepository.saveAndFlush(pgUser);
                long generatedUserId = pgUser.getUserId();

                String generatedEmployeeCode = generateEmployeeCodeFromPolicy(
                        organization, generatedUserId, nowUtc);
                if (usersJpaRepository.existsByOrganizationIdAndEmployeeCodeIgnoreCase(
                        registration.organizationId(), generatedEmployeeCode)
                        || usersRepository.existsById(generatedEmployeeCode)) {
                    throw new IllegalStateException(
                            "Generated employeeCode already exists: " + generatedEmployeeCode);
                }

                pgUser.setEmployeeCode(generatedEmployeeCode);
                pgUser = usersJpaRepository.save(pgUser);

                employeeIdHistoryRepository.save(OrganizationEmployeeIdHistory.builder()
                        .organizationId(registration.organizationId())
                        .userId(generatedUserId)
                        .employeeCode(generatedEmployeeCode)
                        .assignedAt(nowUtc)
                        .status("ACTIVE")
                        .build());
                log.info("Inserted new user in PostgreSQL with generated userId: {}, employeeCode: {}",
                        generatedUserId, generatedEmployeeCode);

                Optional<OrganizationRole> orgRoleOpt = organizationRoleRepository.findById(registration.roleId().longValue());
                if (orgRoleOpt.isPresent() && registration.organizationId().equals(orgRoleOpt.get().getOrganizationId())) {
                    OrganizationUserRoleId userRoleId = new OrganizationUserRoleId(generatedUserId, orgRoleOpt.get().getRoleId());
                    if (!organizationUserRoleRepository.existsById(userRoleId)) {
                        organizationUserRoleRepository.save(OrganizationUserRole.builder()
                                .userId(generatedUserId)
                                .roleId(orgRoleOpt.get().getRoleId())
                                .assignedAt(nowUtc)
                                .assignedBy(generatedUserId)
                                .build());
                    }
                }

                Login pgLogin = new Login();
                applyLoginFields(pgLogin, generatedUserId, registration, nowDate, nowUtc, true);
                pgLogin = loginRepository.save(pgLogin);
                log.info("Inserted new login in PostgreSQL with loginId: {}", pgLogin.getLoginId());

                if (!calendarsRepository.existsByOwnerUserIdAndIsDefaultTrue(generatedUserId)) {
                    String orgTimezone = (organization.getTimezone() != null && !organization.getTimezone().isBlank())
                            ? organization.getTimezone()
                            : "Asia/Kolkata";
                    calendarsRepository.save(Calendars.builder()
                            .organizationId(registration.organizationId())
                            .ownerUserId(generatedUserId)
                            .calendarName("My Calendar")
                            .calendarType("PERSONAL")
                            .colorHex("#6366f1")
                            .timezone(orgTimezone)
                            .isDefault(true)
                            .isPublic(false)
                            .isActive(true)
                            .createdAt(nowUtc)
                            .updatedAt(nowUtc)
                            .build());
                }

                Users mongoUserToSave = Users.builder()
                        .id(generatedEmployeeCode)
                        .firstName(registration.firstName())
                        .lastName(registration.lastName())
                        .email(registration.email())
                        .createdAt(now)
                        .updatedAt(now)
                        .status(registration.status())
                        .avatarUrl(registration.mongoAvatarUrl() != null ? registration.mongoAvatarUrl() : "")
                        .username(registration.username())
                        .build();

                Users savedMongoUser = usersRepository.save(mongoUserToSave);
                if (savedMongoUser == null || savedMongoUser.getId() == null) {
                    throw new IllegalStateException("Failed to persist user in MongoDB");
                }
                savedMongoIdRef.set(savedMongoUser.getId());
                log.info("Inserted Users in MongoDB with id: {}", savedMongoUser.getId());

                savedMongoUser.setUserId(pgUser.getUserId());
                savedMongoUser.setOrganizationId(pgUser.getOrganizationId());
                savedMongoUser.setEmployeeCode(pgUser.getEmployeeCode());
                savedMongoUser.setDepartmentId(pgUser.getDepartmentId());
                savedMongoUser.setRoleId(pgUser.getRoleId());
                savedMongoUser.setMobile(pgUser.getMobile());
                savedMongoUser.setIsOrganizationAdmin(pgUser.getIsOrganizationAdmin());
                savedMongoUser.setIsActive(pgUser.getIsActive());

                return savedMongoUser;
            });

            if (registeredUser == null) {
                throw new IllegalStateException("Registration transaction returned no user");
            }

            emailService.sendOnboardingEmail(
                    registration.email(),
                    registeredUser.getEmployeeCode(),
                    registration.firstName(),
                    registration.lastName(),
                    registration.mobile(),
                    registeredUser.getUsername(),
                    registration.password()
            );

            return registeredUser;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            String savedMongoId = savedMongoIdRef.get();
            if (savedMongoId != null) {
                try {
                    usersRepository.deleteById(savedMongoId);
                    log.warn("Deleted newly inserted MongoDB user {} after transaction failure", savedMongoId);
                } catch (Exception rollbackEx) {
                    log.error("Failed to revert MongoDB user " + savedMongoId, rollbackEx);
                }
            }
            log.error("Error during registration, all changes reverted: {}", ex.getMessage(), ex);
            throw new Exception("Error during registration (all changes reverted): " + ex.getMessage(), ex);
        }
    }

    private ValidatedRegistration validateRegistration(RegisterUserRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request body cannot be null");
        }

        if (request.getOrganizationId() == null || request.getOrganizationId() <= 0) {
            throw new IllegalArgumentException("organizationId is required and must be a positive number");
        }
        Long organizationId = request.getOrganizationId();

        String firstName = validateNameField(request.getFirstName(), "firstName");
        String lastName = validateNameField(request.getLastName(), "lastName");
        String email = validateEmail(request.getEmail());
        String mobile = validateMobile(request.getMobile(), "mobile", true);

        if (request.getRoleId() == null || request.getRoleId() <= 0) {
            throw new IllegalArgumentException("roleId is required and must be a positive number");
        }
        Integer roleId = request.getRoleId();

        String department = requireText(request.getDepartment(), "department", 150);
        Long departmentId = request.getDepartmentId();
        if (departmentId != null && departmentId <= 0) {
            throw new IllegalArgumentException("departmentId must be a positive number when provided");
        }

        if (request.getIsOrganizationAdmin() == null) {
            throw new IllegalArgumentException("isOrganizationAdmin is required");
        }
        Boolean isOrganizationAdmin = request.getIsOrganizationAdmin();

        String status = validateUserStatus(request.getStatus());

        if (request.getIsActive() == null) {
            throw new IllegalArgumentException("isActive is required");
        }
        Boolean isActive = request.getIsActive();

        String username = requireText(request.getUsername(), "username", 150);
        String password = requireText(request.getPassword(), "password", 100);
        String code = validateLoginCode(request.getCode());

        if (request.getIsAccountConfig() == null) {
            throw new IllegalArgumentException("isAccountConfig is required");
        }
        Boolean isAccountConfig = request.getIsAccountConfig();

        if (request.getMfaEnabled() == null) {
            throw new IllegalArgumentException("mfaEnabled is required");
        }
        Boolean mfaEnabled = request.getMfaEnabled();

        // Optional fields validation (userId, id, and employeeCode are always generated and ignored)
        String fatherName = validateOptionalMaxLength(request.getFatherName(), "fatherName", 250);
        String motherName = validateOptionalMaxLength(request.getMotherName(), "motherName", 250);
        String alternateNumber = validateMobile(request.getAlternateNumber(), "alternateNumber", false);
        String address = validateOptionalMaxLength(request.getAddress(), "address", 255);
        String city = validateOptionalMaxLength(request.getCity(), "city", 150);
        Integer pinCode = request.getPinCode();
        if (pinCode != null && pinCode < 0) {
            throw new IllegalArgumentException("pinCode must be a non-negative number");
        }
        String state = validateOptionalMaxLength(request.getState(), "state", 150);
        String country = validateOptionalMaxLength(request.getCountry(), "country", 150);
        String designation = validateOptionalMaxLength(request.getDesignation(), "designation", 150);

        Long reportingManagerId = request.getReportingManagerId();
        if (reportingManagerId != null && reportingManagerId <= 0) {
            throw new IllegalArgumentException("reportingManagerId must be a positive number when provided");
        }

        LocalDate joiningDate = parseOptionalDate(request.getJoiningDate(), "joiningDate");
        String employmentType = validateOptionalMaxLength(request.getEmploymentType(), "employmentType", 30);
        if (employmentType != null) {
            employmentType = employmentType.toUpperCase(Locale.ROOT);
        }

        LocalDate dateOfBirth = parseOptionalDate(request.getDateOfBirth(), "dateOfBirth");
        if (dateOfBirth != null && dateOfBirth.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("dateOfBirth cannot be in the future");
        }

        String gender = validateOptionalMaxLength(request.getGender(), "gender", 5);
        if (gender != null) {
            gender = gender.toLowerCase(Locale.ROOT);
        }
        Boolean maritalStatus = request.getMaritalStatus();
        Integer religionId = request.getReligionId();
        String nationality = validateOptionalMaxLength(request.getNationality(), "nationality", 100);

        String explicitAvatarUrl = trimToNull(request.getAvatarUrl(), 500);
        String explicitImageURL = validateOptionalMaxLength(request.getImageURL(), "imageURL", 250);
        if (explicitImageURL == null && explicitAvatarUrl != null && explicitAvatarUrl.length() <= 250) {
            explicitImageURL = explicitAvatarUrl;
        }
        String mongoAvatarUrl = explicitAvatarUrl != null ? explicitAvatarUrl : explicitImageURL;

        return new ValidatedRegistration(
                organizationId,
                firstName,
                lastName,
                fatherName,
                motherName,
                mobile,
                alternateNumber,
                email,
                address,
                city,
                pinCode != null ? pinCode : 0,
                state,
                country,
                roleId,
                designation,
                departmentId,
                department,
                reportingManagerId,
                joiningDate,
                employmentType,
                isOrganizationAdmin,
                status,
                dateOfBirth,
                gender != null ? gender : "m",
                maritalStatus != null ? maritalStatus : false,
                religionId,
                nationality,
                isActive,
                explicitImageURL,
                mongoAvatarUrl,
                username,
                password,
                code,
                isAccountConfig,
                mfaEnabled
        );
    }

    private long resolveDepartmentId(Long organizationId, Long requestedDeptId, String departmentName, OffsetDateTime nowUtc) {
        if (requestedDeptId != null) {
            Optional<OrganizationDepartment> byId = organizationDepartmentRepository.findById(requestedDeptId);
            if (byId.isPresent()) {
                OrganizationDepartment dept = byId.get();
                if (!organizationId.equals(dept.getOrganizationId())) {
                    throw new IllegalArgumentException(
                            "departmentId " + requestedDeptId + " does not belong to organizationId " + organizationId);
                }
                return dept.getDepartmentId();
            }
        }
        return organizationDepartmentRepository
                .findFirstByOrganizationIdAndDepartmentNameIgnoreCase(organizationId, departmentName)
                .map(OrganizationDepartment::getDepartmentId)
                .orElseGet(() -> organizationDepartmentRepository.save(OrganizationDepartment.builder()
                        .organizationId(organizationId)
                        .departmentName(departmentName)
                        .isActive(true)
                        .createdAt(nowUtc)
                        .updatedAt(nowUtc)
                        .build()).getDepartmentId());
    }

    private void ensureNoDuplicateUserForRegistration(ValidatedRegistration reg) {
        if (usersJpaRepository.existsByEmailIgnoreCase(reg.email())
                || loginRepository.existsByEmailIgnoreCase(reg.email())
                || usersRepository.findByEmail(reg.email()).isPresent()) {
            throw new IllegalArgumentException("User already exists with email: " + reg.email());
        }
        if (usersJpaRepository.existsByMobile(reg.mobile())
                || loginRepository.existsByMobile(reg.mobile())) {
            throw new IllegalArgumentException("User already exists with mobile: " + reg.mobile());
        }
        if (usersRepository.findByUsername(reg.username()).isPresent()) {
            throw new IllegalArgumentException("Username is already registered: " + reg.username());
        }
    }

    /**
     * Generates employeeCode aligned with generated userId, organizationCode, and
     * organization_employee_id_policies (prefix, prefixLength, numericLength, totalLength).
     * Example: prefix="BTS" (prefixLength=3), numericLength=5, totalLength=8, userId=67 -> "BTS00067".
     */
    private String generateEmployeeCodeFromPolicy(Organization organization, long generatedUserId, OffsetDateTime nowUtc) {
        String orgCode = (organization.getOrganizationCode() != null && !organization.getOrganizationCode().isBlank())
                ? organization.getOrganizationCode().trim().toUpperCase(Locale.ROOT)
                : DEFAULT_USER_CODE;

        Optional<OrganizationEmployeeIdPolicy> policyOpt =
                employeeIdPolicyRepository.findByOrganizationId(organization.getOrganizationId());

        String prefix;
        int prefixLength;
        int numericLength;
        int totalLength;

        if (policyOpt.isPresent()) {
            OrganizationEmployeeIdPolicy policy = policyOpt.get();
            prefix = (policy.getPrefix() != null && !policy.getPrefix().isBlank())
                    ? policy.getPrefix().trim().toUpperCase(Locale.ROOT)
                    : orgCode;
            prefixLength = (policy.getPrefixLength() != null && policy.getPrefixLength() >= 0)
                    ? policy.getPrefixLength()
                    : prefix.length();
            if (prefix.length() > prefixLength && prefixLength > 0) {
                prefix = prefix.substring(0, prefixLength);
            } else if (prefix.length() != prefixLength) {
                prefixLength = prefix.length();
            }

            numericLength = (policy.getNumericLength() != null && policy.getNumericLength() > 0)
                    ? policy.getNumericLength()
                    : 5;
            totalLength = (policy.getTotalLength() != null && policy.getTotalLength() > 0)
                    ? policy.getTotalLength()
                    : (prefixLength + numericLength);

            if (prefixLength + numericLength != totalLength) {
                numericLength = Math.max(1, totalLength - prefixLength);
            }

            long nextSeq = policy.getNextNumber() != null ? policy.getNextNumber() : 1L;
            if (generatedUserId >= nextSeq) {
                policy.setNextNumber(generatedUserId + 1);
                policy.setUpdatedAt(nowUtc);
                employeeIdPolicyRepository.save(policy);
            }
        } else {
            prefix = orgCode;
            prefixLength = prefix.length();
            numericLength = Math.max(5, 8 - prefixLength);
            totalLength = prefixLength + numericLength;
        }

        String numericPart = String.format("%0" + numericLength + "d", generatedUserId);
        if (numericPart.length() > numericLength) {
            throw new IllegalStateException(
                    "Generated userId " + generatedUserId + " exceeds policy numericLength " + numericLength);
        }

        String employeeCode = prefix + numericPart;
        if (employeeCode.length() != totalLength) {
            throw new IllegalStateException(
                    "Generated employeeCode '" + employeeCode + "' length (" + employeeCode.length()
                            + ") does not match policy totalLength (" + totalLength + ")");
        }
        return employeeCode;
    }

    private void applyUserFields(
            Users user,
            ValidatedRegistration reg,
            long resolvedDepartmentId,
            String resolvedEmployeeCode,
            LocalDateTime nowLocal,
            boolean isNew
    ) {
        user.setOrganizationId(reg.organizationId());
        user.setEmployeeCode(resolvedEmployeeCode);
        user.setFirstName(reg.firstName());
        user.setLastName(reg.lastName());
        user.setFatherName(reg.fatherName());
        user.setMotherName(reg.motherName());
        user.setEmail(reg.email());
        user.setMobile(reg.mobile());
        user.setAlternateNumber(reg.alternateNumber());
        user.setAddress(reg.address());
        user.setCity(reg.city());
        user.setPinCode(reg.pinCode());
        user.setState(reg.state());
        user.setCountry(reg.country());
        user.setRoleId(reg.roleId());
        user.setDesignation(reg.designation());
        user.setDepartmentId(resolvedDepartmentId);
        user.setReportingManagerId(reg.reportingManagerId());
        user.setJoiningDate(reg.joiningDate());
        user.setEmploymentType(reg.employmentType());
        user.setIsOrganizationAdmin(reg.isOrganizationAdmin());
        user.setStatus(reg.status());
        user.setDateOfBirth(reg.dateOfBirth());
        user.setGender(reg.gender());
        user.setMaritalStatus(reg.maritalStatus());
        user.setReligionId(reg.religionId());
        user.setNationality(reg.nationality());
        user.setIsActive(reg.isActive());
        user.setImageURL(reg.imageURL());
        user.setUpdatedBy(0L);
        user.setUpdatedOn(nowLocal);
        if (isNew) {
            user.setCreatedBy(0L);
            user.setCreatedOn(nowLocal);
        }
    }

    private void applyLoginFields(
            Login login,
            long userId,
            ValidatedRegistration reg,
            Date nowDate,
            OffsetDateTime nowUtc,
            boolean isNew
    ) {
        login.setUserId(userId);
        login.setOrganizationId(reg.organizationId());
        login.setEmail(reg.email());
        login.setMobile(reg.mobile());
        if (reg.password() != null && !reg.password().isBlank()) {
            login.setPassword(reg.password());
            login.setPasswordUpdatedAt(nowUtc);
        }
        login.setRoleId(reg.roleId());
        login.setIsAccountConfig(reg.isAccountConfig());
        login.setIsActive(reg.isActive());
        login.setCode(reg.code());
        login.setMfaEnabled(reg.mfaEnabled());
        login.setUpdatedBy(0L);
        login.setUpdatedOn(nowDate);
        if (isNew) {
            login.setFailedLoginAttempts(0);
            login.setCreatedBy(0L);
            login.setCreatedOn(nowDate);
        } else if (login.getFailedLoginAttempts() == null) {
            login.setFailedLoginAttempts(0);
        }
    }

    private String validateNameField(String rawValue, String fieldLabel) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldLabel + " is required for registration");
        }
        String value = rawValue.trim();
        if (value.length() > 150) {
            throw new IllegalArgumentException(fieldLabel + " must not exceed 150 characters");
        }
        if (!NAME_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException(fieldLabel + " contains invalid characters");
        }
        return value;
    }

    private String validateMobile(String rawMobile, String fieldLabel, boolean required) {
        if (rawMobile == null || rawMobile.trim().isEmpty()) {
            if (required) {
                throw new IllegalArgumentException(fieldLabel + " is required for registration");
            }
            return null;
        }
        String normalized = rawMobile.trim().replaceAll("[\\s\\-()]", "");
        if (normalized.length() > 50 || !MOBILE_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException(
                    fieldLabel + " is invalid (expected 10 to 15 digits, optional leading +)");
        }
        return normalized;
    }

    private String validateEmail(String rawEmail) {
        if (rawEmail == null || rawEmail.trim().isEmpty()) {
            throw new IllegalArgumentException("email is required for registration");
        }
        String normalized = rawEmail.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 150 || !EMAIL_PATTERN.matcher(normalized).matches()) {
            throw new IllegalArgumentException("email address format is invalid");
        }
        return normalized;
    }

    private String validateUserStatus(String rawStatus) {
        if (rawStatus == null || rawStatus.trim().isEmpty()) {
            throw new IllegalArgumentException("status is required for registration");
        }
        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!VALID_USER_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException(
                    "Invalid status '" + rawStatus + "'. Allowed values: " + VALID_USER_STATUSES);
        }
        return normalized;
    }

    private String validateLoginCode(String rawCode) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            throw new IllegalArgumentException("code is required for registration");
        }
        String normalized = rawCode.trim().toUpperCase(Locale.ROOT);
        if (normalized.length() > 5) {
            throw new IllegalArgumentException("code must not exceed 5 characters");
        }
        return normalized;
    }

    private String requireText(String rawValue, String fieldLabel, int maxLen) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldLabel + " is required for registration");
        }
        String trimmed = rawValue.trim();
        if (trimmed.length() > maxLen) {
            throw new IllegalArgumentException(fieldLabel + " must not exceed " + maxLen + " characters");
        }
        return trimmed;
    }

    private String validateOptionalMaxLength(String rawValue, String fieldLabel, int maxLen) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            return null;
        }
        String trimmed = rawValue.trim();
        if (trimmed.length() > maxLen) {
            throw new IllegalArgumentException(fieldLabel + " must not exceed " + maxLen + " characters");
        }
        return trimmed;
    }

    private String trimToNull(String value, int maxLen) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private LocalDate parseOptionalDate(String rawDate, String fieldLabel) {
        if (rawDate == null || rawDate.trim().isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(rawDate.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(fieldLabel + " must be in YYYY-MM-DD format");
        }
    }

    private Long findMatchingPostgresLoginId(long userId, String email, String mobile) {
        String sql = """
                SELECT DISTINCT "loginId" FROM login
                WHERE "userId" = ?
                   OR LOWER(email) = ?
                   OR mobile = ?
                """;
        List<Long> matches = jdbcTemplate.queryForList(sql, Long.class, userId, email, mobile);
        if (matches.size() > 1) {
            throw new IllegalArgumentException(
                    "Conflicting PostgreSQL login records found for the provided userId, email, and mobile");
        }
        return matches.isEmpty() ? null : matches.get(0);
    }

    private Users findMatchingMongoUser(String requestedMongoId, String formattedUserId, String email) {
        if (requestedMongoId != null) {
            Optional<Users> byRequestedId = usersRepository.findById(requestedMongoId);
            if (byRequestedId.isPresent()) {
                return byRequestedId.get();
            }
        }
        Optional<Users> byFormattedId = usersRepository.findById(formattedUserId);
        if (byFormattedId.isPresent()) {
            return byFormattedId.get();
        }
        return usersRepository.findByEmail(email).orElse(null);
    }

    private record ValidatedRegistration(
            Long organizationId,
            String firstName,
            String lastName,
            String fatherName,
            String motherName,
            String mobile,
            String alternateNumber,
            String email,
            String address,
            String city,
            Integer pinCode,
            String state,
            String country,
            Integer roleId,
            String designation,
            Long departmentId,
            String department,
            Long reportingManagerId,
            LocalDate joiningDate,
            String employmentType,
            Boolean isOrganizationAdmin,
            String status,
            LocalDate dateOfBirth,
            String gender,
            Boolean maritalStatus,
            Integer religionId,
            String nationality,
            Boolean isActive,
            String imageURL,
            String mongoAvatarUrl,
            String username,
            String password,
            String code,
            Boolean isAccountConfig,
            Boolean mfaEnabled
    ) {}

    private String generateRandomPassword(int length) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private long extractNumericUserId(String id) {
        if (id == null || id.trim().isEmpty()) {
            return 0L;
        }
        try {
            return UtilService.extractEmployeeId(id.trim(), "BOT");
        } catch (Exception e) {
            String digits = id.replaceAll("\\D+", "");
            if (!digits.isEmpty()) {
                try {
                    return Long.parseLong(digits);
                } catch (NumberFormatException ex) {
                    return 0L;
                }
            }
        }
        return 0L;
    }

    private UserDetail findUserDetailById(long userId) {
        if (userId <= 0) {
            return null;
        }
        try {
            List<UserDetail> list = dbManager.queryList("select * from users where userId = " + userId, UserDetail.class);
            if (list != null && !list.isEmpty()) {
                return list.get(0);
            }
        } catch (Exception e) {
            log.debug("Error querying user by userId via queryList: {}", e.getMessage());
        }
        try {
            return dbManager.getById(userId, UserDetail.class);
        } catch (Exception e) {
            log.debug("UserDetail not found by userId {}: {}", userId, e.getMessage());
        }
        return null;
    }

    private UserDetail findUserDetailByEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            return null;
        }
        String sanitizedEmail = email.trim().replace("'", "''");
        try {
            List<UserDetail> list = dbManager.queryList("select * from users where email = '" + sanitizedEmail + "'", UserDetail.class);
            if (list != null && !list.isEmpty()) {
                return list.get(0);
            }
        } catch (Exception e) {
            log.debug("Error querying user by email via queryList: {}", e.getMessage());
        }
        try {
            return dbManager.queryRaw("select * from users where email = '" + sanitizedEmail + "'", UserDetail.class);
        } catch (Exception e) {
            log.debug("UserDetail not found by email {}: {}", email, e.getMessage());
        }
        return null;
    }

    private Login findLoginByUserId(long userId) {
        if (userId <= 0) {
            return null;
        }
        try {
            List<Login> list = dbManager.queryList("select * from login where userId = " + userId, Login.class);
            if (list != null && !list.isEmpty()) {
                return list.get(0);
            }
        } catch (Exception e) {
            log.debug("Error querying login by userId via queryList: {}", e.getMessage());
        }
        try {
            return dbManager.queryRaw("select * from login where userId = " + userId, Login.class);
        } catch (Exception e) {
            log.debug("Login not found by userId {}: {}", userId, e.getMessage());
        }
        return null;
    }

    private Login findLoginByEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            return null;
        }
        String sanitizedEmail = email.trim().replace("'", "''");
        try {
            List<Login> list = dbManager.queryList("select * from login where email = '" + sanitizedEmail + "'", Login.class);
            if (list != null && !list.isEmpty()) {
                return list.get(0);
            }
        } catch (Exception e) {
            log.debug("Error querying login by email via queryList: {}", e.getMessage());
        }
        try {
            return dbManager.queryRaw("select * from login where email = '" + sanitizedEmail + "'", Login.class);
        } catch (Exception e) {
            log.debug("Login not found by email {}: {}", email, e.getMessage());
        }
        return null;
    }

    private Users cloneMongoUser(Users source) {
        if (source == null) {
            return null;
        }
        return Users.builder()
                .id(source.getId())
                .avatarUrl(source.getAvatarUrl())
                .createdAt(source.getCreatedAt())
                .email(source.getEmail())
                .firstName(source.getFirstName())
                .lastName(source.getLastName())
                .status(source.getStatus())
                .updatedAt(source.getUpdatedAt())
                .username(source.getUsername())
                .build();
    }

    private UserDetail cloneUserDetail(UserDetail source) {
        if (source == null) {
            return null;
        }
        return UserDetail.builder()
                .userId(source.getUserId())
                .firstName(source.getFirstName())
                .lastName(source.getLastName())
                .fatherName(source.getFatherName())
                .motherName(source.getMotherName())
                .email(source.getEmail())
                .mobile(source.getMobile())
                .alternateNumber(source.getAlternateNumber())
                .address(source.getAddress())
                .city(source.getCity())
                .pinCode(source.getPinCode())
                .state(source.getState())
                .country(source.getCountry())
                .roleId(source.getRoleId())
                .isActive(source.isActive())
                .imageURL(source.getImageURL())
                .createdBy(source.getCreatedBy())
                .updatedBy(source.getUpdatedBy())
                .createdOn(source.getCreatedOn())
                .updatedOn(source.getUpdatedOn())
                .dateOfBirth(source.getDateOfBirth())
                .gender(source.getGender())
                .maritalStatus(source.isMaritalStatus())
                .religionId(source.getReligionId())
                .nationality(source.getNationality())
                .build();
    }

    private Login cloneLogin(Login source) {
        if (source == null) {
            return null;
        }
        return Login.builder()
                .loginId(source.getLoginId())
                .userId(source.getUserId())
                .email(source.getEmail())
                .mobile(source.getMobile())
                .password(source.getPassword())
                .deviceId(source.getDeviceId())
                .roleId(source.getRoleId())
                .isAccountConfig(source.getIsAccountConfig())
                .isActive(source.getIsActive())
                .refreshToken(source.getRefreshToken())
                .code(source.getCode())
                .createdBy(source.getCreatedBy())
                .updatedBy(source.getUpdatedBy())
                .createdOn(source.getCreatedOn())
                .updatedOn(source.getUpdatedOn())
                .build();
    }

    private void rollbackUserChanges(
            boolean mongoMutated, Users originalMongoUser, String savedMongoId,
            boolean userDetailMutated, UserDetail originalUserDetail, long numericUserId,
            boolean loginMutated, Login originalLogin, Long savedLoginId
    ) {
        log.warn("Rolling back user changes across MongoDB and MySQL...");

        // 1. Rollback MySQL login first (respecting potential foreign key constraints)
        if (loginMutated) {
            try {
                if (originalLogin != null) {
                    dbManager.save(originalLogin);
                    log.info("Rolled back MySQL Login to original state for loginId: {}", originalLogin.getLoginId());
                } else if (savedLoginId != null && savedLoginId > 0) {
                    dbManager.execute("delete from login where loginId = " + savedLoginId);
                    log.info("Deleted newly created MySQL Login with loginId: {}", savedLoginId);
                } else if (numericUserId > 0) {
                    dbManager.execute("delete from login where userId = " + numericUserId);
                    log.info("Deleted newly created MySQL Login for userId: {}", numericUserId);
                }
            } catch (Exception ex) {
                log.error("Failed to rollback MySQL Login: {}", ex.getMessage(), ex);
            }
        }

        // 2. Rollback MySQL users (UserDetail)
        if (userDetailMutated) {
            try {
                if (originalUserDetail != null) {
                    dbManager.save(originalUserDetail);
                    log.info("Rolled back MySQL UserDetail to original state for userId: {}", originalUserDetail.getUserId());
                } else if (numericUserId > 0) {
                    dbManager.execute("delete from users where userId = " + numericUserId);
                    log.info("Deleted newly created MySQL UserDetail with userId: {}", numericUserId);
                }
            } catch (Exception ex) {
                log.error("Failed to rollback MySQL UserDetail: {}", ex.getMessage(), ex);
            }
        }

        // 3. Rollback MongoDB users collection
        if (mongoMutated) {
            try {
                if (originalMongoUser != null) {
                    usersRepository.save(originalMongoUser);
                    log.info("Rolled back MongoDB Users to original state for id: {}", originalMongoUser.getId());
                } else if (savedMongoId != null) {
                    usersRepository.deleteById(savedMongoId);
                    log.info("Deleted newly created MongoDB Users with id: {}", savedMongoId);
                }
            } catch (Exception ex) {
                log.error("Failed to rollback MongoDB user: {}", ex.getMessage(), ex);
            }
        }
    }

    /**
     * Update an existing user across both MySQL (UserDetail, Login) and MongoDB (Users).
     * If user does not exist in MongoDB, create it; otherwise update.
     * If user does not exist in MySQL, create it; otherwise update.
     * Ensures MongoDB and MySQL are always in sync.
     * Mandatory: records must exist/be updated in all 3 tables:
     *   1) MongoDB: users collection
     *   2) MySQL: users table (UserDetail)
     *   3) MySQL: login table (Login)
     * If in any one table the record is missing, undo/rollback everything.
     */
    public Users updateUser(UpdateUserRequest request) throws Exception {
        if (request == null) {
            throw new IllegalArgumentException("Request body cannot be null");
        }
        if (request.getOrganizationId() == null || request.getOrganizationId() <= 0) {
            throw new IllegalArgumentException("organizationId is required and must be a positive number");
        }
        if (request.getUserId() == null || request.getUserId() <= 0) {
            throw new IllegalArgumentException("userId is mandatory for updating a user and must not be null, empty, or 0");
        }
        String cleanEmployeeCode = trimToNull(request.getEmployeeCode(), 50);
        if (cleanEmployeeCode == null || "0".equals(cleanEmployeeCode)) {
            throw new IllegalArgumentException("employeeCode is mandatory for updating a user and must not be null, empty, or 0");
        }

        Users existingPg = usersJpaRepository.findById(request.getUserId())
                .orElseThrow(() -> new IllegalArgumentException("User not found with userId: " + request.getUserId()));

        String resolvedEmail = trimToNull(request.getEmail(), 150);
        if (resolvedEmail == null) {
            resolvedEmail = existingPg.getEmail();
        }
        String resolvedMobile = trimToNull(request.getMobile(), 50);
        if (resolvedMobile == null) {
            resolvedMobile = existingPg.getMobile();
        }

        Long existingLoginId = findMatchingPostgresLoginId(existingPg.getUserId(), resolvedEmail, resolvedMobile);
        Login existingLogin = existingLoginId != null ? loginRepository.findById(existingLoginId).orElse(null) : null;

        Users existingMongo = findMatchingMongoUser(
                trimToNull(request.getId(), 50),
                cleanEmployeeCode.toUpperCase(Locale.ROOT),
                resolvedEmail != null ? resolvedEmail.toLowerCase(Locale.ROOT) : null
        );

        String resolvedDepartment = trimToNull(request.getDepartment(), 150);
        if (resolvedDepartment == null && existingPg.getDepartmentId() != null) {
            resolvedDepartment = organizationDepartmentRepository.findById(existingPg.getDepartmentId())
                    .map(OrganizationDepartment::getDepartmentName)
                    .orElse(null);
        }
        if (resolvedDepartment == null) {
            resolvedDepartment = "General";
        }

        String resolvedUsername = trimToNull(request.getUsername(), 150);
        if (resolvedUsername == null && existingMongo != null) {
            resolvedUsername = existingMongo.getUsername();
        }
        if (resolvedUsername == null) {
            String f = trimToNull(request.getFirstName(), 150);
            if (f == null) f = existingPg.getFirstName();
            String l = trimToNull(request.getLastName(), 150);
            if (l == null) l = existingPg.getLastName();
            resolvedUsername = (f != null ? f.toLowerCase(Locale.ROOT) : "user")
                    + "." + (l != null && !l.isBlank() ? l.toLowerCase(Locale.ROOT) : "user");
        }

        String resolvedStatus = trimToNull(request.getStatus(), 30);
        if (resolvedStatus == null) {
            resolvedStatus = existingPg.getStatus() != null ? existingPg.getStatus() : "ACTIVE";
        }

        String resolvedCode = trimToNull(request.getCode(), 5);
        if (resolvedCode == null && existingLogin != null) {
            resolvedCode = existingLogin.getCode();
        }
        if (resolvedCode == null) {
            resolvedCode = DEFAULT_USER_CODE;
        }

        RegisterUserRequest registerRequest = RegisterUserRequest.builder()
                .id(trimToNull(request.getId(), 50))
                .userId(request.getUserId())
                .organizationId(request.getOrganizationId())
                .employeeCode(cleanEmployeeCode.toUpperCase(Locale.ROOT))
                .firstName(trimToNull(request.getFirstName(), 150) != null ? request.getFirstName() : existingPg.getFirstName())
                .lastName(request.getLastName() != null ? request.getLastName() : (existingPg.getLastName() != null ? existingPg.getLastName() : ""))
                .fatherName(request.getFatherName() != null ? request.getFatherName() : existingPg.getFatherName())
                .motherName(request.getMotherName() != null ? request.getMotherName() : existingPg.getMotherName())
                .email(resolvedEmail)
                .mobile(resolvedMobile)
                .alternateNumber(request.getAlternateNumber() != null ? request.getAlternateNumber() : existingPg.getAlternateNumber())
                .address(request.getAddress() != null ? request.getAddress() : existingPg.getAddress())
                .city(request.getCity() != null ? request.getCity() : existingPg.getCity())
                .pinCode(request.getPinCode() != null ? request.getPinCode() : existingPg.getPinCode())
                .state(request.getState() != null ? request.getState() : existingPg.getState())
                .country(request.getCountry() != null ? request.getCountry() : existingPg.getCountry())
                .roleId(request.getRoleId() != null ? request.getRoleId() : (existingPg.getRoleId() != null ? existingPg.getRoleId() : 4))
                .designation(request.getDesignation() != null ? request.getDesignation() : existingPg.getDesignation())
                .departmentId(request.getDepartmentId() != null ? request.getDepartmentId() : existingPg.getDepartmentId())
                .department(resolvedDepartment)
                .reportingManagerId(request.getReportingManagerId() != null ? request.getReportingManagerId() : existingPg.getReportingManagerId())
                .joiningDate(request.getJoiningDate() != null ? request.getJoiningDate() : (existingPg.getJoiningDate() != null ? existingPg.getJoiningDate().toString() : null))
                .employmentType(request.getEmploymentType() != null ? request.getEmploymentType() : existingPg.getEmploymentType())
                .isOrganizationAdmin(request.getIsOrganizationAdmin() != null ? request.getIsOrganizationAdmin() : Boolean.TRUE.equals(existingPg.getIsOrganizationAdmin()))
                .status(resolvedStatus)
                .dateOfBirth(request.getDateOfBirth() != null ? request.getDateOfBirth() : (existingPg.getDateOfBirth() != null ? existingPg.getDateOfBirth().toString() : null))
                .gender(request.getGender() != null ? request.getGender() : existingPg.getGender())
                .maritalStatus(request.getMaritalStatus() != null ? request.getMaritalStatus() : existingPg.getMaritalStatus())
                .religionId(request.getReligionId() != null ? request.getReligionId() : existingPg.getReligionId())
                .nationality(request.getNationality() != null ? request.getNationality() : existingPg.getNationality())
                .isActive(request.getIsActive() != null ? request.getIsActive() : (existingPg.getIsActive() != null ? existingPg.getIsActive() : Boolean.TRUE))
                .imageURL(request.getImageURL() != null ? request.getImageURL() : existingPg.getImageURL())
                .avatarUrl(request.getAvatarUrl() != null ? request.getAvatarUrl() : (existingMongo != null ? existingMongo.getAvatarUrl() : existingPg.getImageURL()))
                .username(resolvedUsername)
                .password(request.getPassword())
                .code(resolvedCode)
                .isAccountConfig(request.getIsAccountConfig() != null ? request.getIsAccountConfig() : (existingLogin != null && existingLogin.getIsAccountConfig() != null ? existingLogin.getIsAccountConfig() : Boolean.TRUE))
                .mfaEnabled(request.getMfaEnabled() != null ? request.getMfaEnabled() : (existingLogin != null && existingLogin.getMfaEnabled() != null ? existingLogin.getMfaEnabled() : Boolean.FALSE))
                .build();

        return registerUser(registerRequest);
    }
}
