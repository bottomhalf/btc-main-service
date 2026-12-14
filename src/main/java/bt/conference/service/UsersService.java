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
     * Register or update a user under an organization across PostgreSQL (users, login,
     * departments, employee ID history, user roles, calendar) and MongoDB (users).
     * Validates all mandatory organization-onboarding user fields, updates existing records
     * if matched by userId, email, or mobile, or inserts new ones transactionally, and
     * publishes an onboarding email to Kafka for newly registered users.
     */
    public Users registerUser(RegisterUserRequest request) throws Exception {
        ValidatedRegistration registration = validateRegistration(request);

        Timestamp timestamp = new Timestamp(System.currentTimeMillis());
        LocalDateTime nowLocal = timestamp.toLocalDateTime();
        Instant now = Instant.now();
        OffsetDateTime nowUtc = OffsetDateTime.now(ZoneOffset.UTC);
        Date nowDate = Date.from(now);

        AtomicReference<Users> originalMongoUserRef = new AtomicReference<>();
        AtomicReference<String> savedMongoIdRef = new AtomicReference<>();
        AtomicReference<Boolean> mongoMutatedRef = new AtomicReference<>(false);
        AtomicBoolean isNewUserRef = new AtomicBoolean(false);
        AtomicReference<String> temporaryPasswordRef = new AtomicReference<>();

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

                Long existingPgUserId = findMatchingPostgresUserId(
                        registration.requestedUserId(), registration.email(), registration.mobile());
                Users pgUser;
                String resolvedEmployeeCode;

                if (existingPgUserId != null) {
                    pgUser = usersJpaRepository.findById(existingPgUserId)
                            .orElseThrow(() -> new IllegalStateException(
                                    "PostgreSQL user disappeared during update: " + existingPgUserId));
                    resolvedEmployeeCode = resolveEmployeeCodeForUpdate(
                            registration.organizationId(),
                            existingPgUserId,
                            registration.employeeCode(),
                            pgUser.getEmployeeCode(),
                            nowUtc
                    );
                    applyUserFields(pgUser, registration, resolvedDepartmentId, resolvedEmployeeCode, nowLocal, false);
                    pgUser = usersJpaRepository.save(pgUser);
                    log.info("Updated existing user in PostgreSQL with userId: {}", pgUser.getUserId());
                } else {
                    if (registration.password() == null || registration.password().isBlank()) {
                        throw new IllegalArgumentException("password is required for registration");
                    }
                    resolvedEmployeeCode = resolveEmployeeCodeForInsert(
                            registration.organizationId(),
                            registration.employeeCode(),
                            registration.code(),
                            nowUtc
                    );
                    pgUser = new Users();
                    applyUserFields(pgUser, registration, resolvedDepartmentId, resolvedEmployeeCode, nowLocal, true);
                    pgUser = usersJpaRepository.save(pgUser);
                    isNewUserRef.set(true);

                    employeeIdHistoryRepository.save(OrganizationEmployeeIdHistory.builder()
                            .organizationId(registration.organizationId())
                            .userId(pgUser.getUserId())
                            .employeeCode(resolvedEmployeeCode)
                            .assignedAt(nowUtc)
                            .status("ACTIVE")
                            .build());
                    log.info("Inserted new user in PostgreSQL with userId: {}, employeeCode: {}",
                            pgUser.getUserId(), resolvedEmployeeCode);
                }

                long targetUserId = pgUser.getUserId();

                Optional<OrganizationRole> orgRoleOpt = organizationRoleRepository.findById(registration.roleId().longValue());
                if (orgRoleOpt.isPresent() && registration.organizationId().equals(orgRoleOpt.get().getOrganizationId())) {
                    OrganizationUserRoleId userRoleId = new OrganizationUserRoleId(targetUserId, orgRoleOpt.get().getRoleId());
                    if (!organizationUserRoleRepository.existsById(userRoleId)) {
                        organizationUserRoleRepository.save(OrganizationUserRole.builder()
                                .userId(targetUserId)
                                .roleId(orgRoleOpt.get().getRoleId())
                                .assignedAt(nowUtc)
                                .assignedBy(targetUserId)
                                .build());
                    }
                }

                Long existingLoginId = findMatchingPostgresLoginId(
                        targetUserId, registration.email(), registration.mobile());
                if (existingLoginId != null) {
                    Login pgLogin = loginRepository.findById(existingLoginId)
                            .orElseThrow(() -> new IllegalStateException(
                                    "PostgreSQL login disappeared during update: " + existingLoginId));
                    applyLoginFields(pgLogin, targetUserId, registration, nowDate, nowUtc, false);
                    loginRepository.save(pgLogin);
                    log.info("Updated existing login in PostgreSQL with loginId: {}", existingLoginId);
                } else {
                    if (registration.password() == null || registration.password().isBlank()) {
                        throw new IllegalArgumentException("password is required for registration");
                    }
                    Login pgLogin = new Login();
                    applyLoginFields(pgLogin, targetUserId, registration, nowDate, nowUtc, true);
                    pgLogin = loginRepository.save(pgLogin);
                    temporaryPasswordRef.set(registration.password());
                    log.info("Inserted new login in PostgreSQL with loginId: {}", pgLogin.getLoginId());
                }

                if (!calendarsRepository.existsByOwnerUserIdAndIsDefaultTrue(targetUserId)) {
                    String orgTimezone = (organization.getTimezone() != null && !organization.getTimezone().isBlank())
                            ? organization.getTimezone()
                            : "Asia/Kolkata";
                    calendarsRepository.save(Calendars.builder()
                            .organizationId(registration.organizationId())
                            .ownerUserId(targetUserId)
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

                String mongoId = registration.requestedMongoId() != null
                        ? registration.requestedMongoId()
                        : (resolvedEmployeeCode != null && !resolvedEmployeeCode.isBlank()
                            ? resolvedEmployeeCode
                            : String.format("%s%05d", registration.code(), targetUserId));

                Users existingMongoUser = findMatchingMongoUser(
                        registration.requestedMongoId(), mongoId, registration.email());

                Optional<Users> mongoByUsername = usersRepository.findByUsername(registration.username());
                if (mongoByUsername.isPresent()
                        && (existingMongoUser == null || !mongoByUsername.get().getId().equals(existingMongoUser.getId()))) {
                    throw new IllegalArgumentException("Username is already registered: " + registration.username());
                }

                Users mongoUserToSave;
                if (existingMongoUser != null) {
                    originalMongoUserRef.set(cloneMongoUser(existingMongoUser));
                    existingMongoUser.setFirstName(registration.firstName());
                    existingMongoUser.setLastName(registration.lastName());
                    existingMongoUser.setEmail(registration.email());
                    existingMongoUser.setStatus(registration.status());
                    existingMongoUser.setUsername(registration.username());
                    existingMongoUser.setUpdatedAt(now);
                    if (registration.mongoAvatarUrl() != null) {
                        existingMongoUser.setAvatarUrl(registration.mongoAvatarUrl());
                    }
                    mongoUserToSave = existingMongoUser;
                } else {
                    mongoUserToSave = Users.builder()
                            .id(mongoId)
                            .firstName(registration.firstName())
                            .lastName(registration.lastName())
                            .email(registration.email())
                            .createdAt(now)
                            .updatedAt(now)
                            .status(registration.status())
                            .avatarUrl(registration.mongoAvatarUrl() != null ? registration.mongoAvatarUrl() : "")
                            .username(registration.username())
                            .build();
                }

                Users savedMongoUser = usersRepository.save(mongoUserToSave);
                if (savedMongoUser == null || savedMongoUser.getId() == null) {
                    throw new IllegalStateException("Failed to persist user in MongoDB");
                }
                savedMongoIdRef.set(savedMongoUser.getId());
                mongoMutatedRef.set(true);
                log.info("{} Users in MongoDB with id: {}",
                        existingMongoUser != null ? "Updated" : "Inserted", savedMongoUser.getId());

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

            if (isNewUserRef.get() && temporaryPasswordRef.get() != null) {
                emailService.sendOnboardingEmail(
                        registration.email(),
                        registeredUser.getId(),
                        registration.firstName(),
                        registration.lastName(),
                        registration.mobile(),
                        registeredUser.getUsername(),
                        temporaryPasswordRef.get()
                );
            }

            return registeredUser;
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            if (Boolean.TRUE.equals(mongoMutatedRef.get())) {
                Users originalMongoUser = originalMongoUserRef.get();
                String savedMongoId = savedMongoIdRef.get();
                try {
                    if (originalMongoUser != null) {
                        usersRepository.save(originalMongoUser);
                        log.warn("Reverted MongoDB user {} to original state after transaction failure", originalMongoUser.getId());
                    } else if (savedMongoId != null) {
                        usersRepository.deleteById(savedMongoId);
                        log.warn("Deleted newly inserted MongoDB user {} after transaction failure", savedMongoId);
                    }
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

        Long requestedUserId = request.getUserId();
        String requestedMongoId = trimToNull(request.getId(), 50);
        if (requestedUserId == null && requestedMongoId != null) {
            long extracted = extractNumericUserId(requestedMongoId);
            if (extracted > 0) {
                requestedUserId = extracted;
            }
        }
        if (requestedUserId != null && requestedUserId <= 0) {
            requestedUserId = null;
        }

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
        String password = validateOptionalMaxLength(request.getPassword(), "password", 100);
        String code = validateLoginCode(request.getCode());

        if (request.getIsAccountConfig() == null) {
            throw new IllegalArgumentException("isAccountConfig is required");
        }
        Boolean isAccountConfig = request.getIsAccountConfig();

        if (request.getMfaEnabled() == null) {
            throw new IllegalArgumentException("mfaEnabled is required");
        }
        Boolean mfaEnabled = request.getMfaEnabled();

        // Optional fields validation
        String employeeCode = trimToNull(request.getEmployeeCode(), 50);
        if (employeeCode != null) {
            employeeCode = employeeCode.toUpperCase(Locale.ROOT);
        }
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
                requestedUserId,
                requestedMongoId,
                organizationId,
                employeeCode,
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

    private String resolveEmployeeCodeForInsert(
            Long organizationId, String requestedEmployeeCode, String loginCode, OffsetDateTime nowUtc) {
        Optional<OrganizationEmployeeIdPolicy> policyOpt = employeeIdPolicyRepository.findByOrganizationId(organizationId);

        if (requestedEmployeeCode != null) {
            if (usersJpaRepository.existsByOrganizationIdAndEmployeeCodeIgnoreCase(organizationId, requestedEmployeeCode)) {
                throw new IllegalArgumentException(
                        "Employee code " + requestedEmployeeCode + " already exists in organizationId: " + organizationId);
            }
            policyOpt.ifPresent(policy -> advancePolicySequenceIfMatched(policy, requestedEmployeeCode, nowUtc));
            return requestedEmployeeCode;
        }

        if (policyOpt.isPresent()) {
            OrganizationEmployeeIdPolicy policy = policyOpt.get();
            long seq = policy.getNextNumber() != null ? policy.getNextNumber() : 1L;
            int numericLen = policy.getNumericLength() != null ? policy.getNumericLength() : 5;
            String prefix = policy.getPrefix() != null ? policy.getPrefix() : "";
            String sep = policy.getSeparator() != null ? policy.getSeparator() : "";
            String candidate = prefix + sep + String.format("%0" + numericLen + "d", seq);
            while (usersJpaRepository.existsByOrganizationIdAndEmployeeCodeIgnoreCase(organizationId, candidate)) {
                seq++;
                candidate = prefix + sep + String.format("%0" + numericLen + "d", seq);
            }
            policy.setNextNumber(seq + 1);
            policy.setUpdatedAt(nowUtc);
            employeeIdPolicyRepository.save(policy);
            return candidate;
        }

        long nextSeq = 1L;
        String candidate = loginCode + String.format("%05d", nextSeq);
        while (usersJpaRepository.existsByOrganizationIdAndEmployeeCodeIgnoreCase(organizationId, candidate)) {
            nextSeq++;
            candidate = loginCode + String.format("%05d", nextSeq);
        }
        return candidate;
    }

    private String resolveEmployeeCodeForUpdate(
            Long organizationId, long existingUserId, String requestedEmployeeCode, String currentEmployeeCode, OffsetDateTime nowUtc) {
        if (requestedEmployeeCode != null) {
            if (usersJpaRepository.existsByOrganizationIdAndEmployeeCodeIgnoreCaseAndUserIdNot(
                    organizationId, requestedEmployeeCode, existingUserId)) {
                throw new IllegalArgumentException(
                        "Employee code " + requestedEmployeeCode + " is already assigned to another user in organizationId: " + organizationId);
            }
            employeeIdPolicyRepository.findByOrganizationId(organizationId)
                    .ifPresent(policy -> advancePolicySequenceIfMatched(policy, requestedEmployeeCode, nowUtc));
            return requestedEmployeeCode;
        }
        if (currentEmployeeCode != null && !currentEmployeeCode.isBlank()) {
            return currentEmployeeCode;
        }
        return resolveEmployeeCodeForInsert(organizationId, null, DEFAULT_USER_CODE, nowUtc);
    }

    private void advancePolicySequenceIfMatched(
            OrganizationEmployeeIdPolicy policy, String employeeCode, OffsetDateTime nowUtc) {
        String prefix = policy.getPrefix() != null ? policy.getPrefix() : "";
        String sep = policy.getSeparator() != null ? policy.getSeparator() : "";
        String fullPrefix = prefix + sep;
        if (employeeCode.startsWith(fullPrefix) && employeeCode.length() > fullPrefix.length()) {
            String suffix = employeeCode.substring(fullPrefix.length());
            if (suffix.chars().allMatch(Character::isDigit)) {
                try {
                    long num = Long.parseLong(suffix);
                    if (policy.getNextNumber() == null || num >= policy.getNextNumber()) {
                        policy.setNextNumber(num + 1);
                        policy.setUpdatedAt(nowUtc);
                        employeeIdPolicyRepository.save(policy);
                    }
                } catch (NumberFormatException ignored) {
                    // Ignore non-numeric or overflow suffix
                }
            }
        }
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

    private Long findMatchingPostgresUserId(Long userId, String email, String mobile) {
        List<Long> matches;
        if (userId != null) {
            String sql = """
                    SELECT DISTINCT "userId" FROM users
                    WHERE "userId" = ? OR LOWER(email) = ? OR mobile = ?
                    """;
            matches = jdbcTemplate.queryForList(sql, Long.class, userId, email, mobile);
        } else {
            String sql = """
                    SELECT DISTINCT "userId" FROM users
                    WHERE LOWER(email) = ? OR mobile = ?
                    """;
            matches = jdbcTemplate.queryForList(sql, Long.class, email, mobile);
        }
        if (matches.size() > 1) {
            throw new IllegalArgumentException(
                    "Conflicting PostgreSQL user records found for the provided userId, email, and mobile");
        }
        return matches.isEmpty() ? null : matches.get(0);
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
            Long requestedUserId,
            String requestedMongoId,
            Long organizationId,
            String employeeCode,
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
            throw new Exception("Request body cannot be null");
        }

        String reqId = (request.getId() != null && !request.getId().trim().isEmpty()) ? request.getId().trim() : null;
        String reqEmail = (request.getEmail() != null && !request.getEmail().trim().isEmpty()) ? request.getEmail().trim().toLowerCase() : null;
        Long reqUserId = (request.getUserId() != null && request.getUserId() > 0) ? request.getUserId() : null;

        long numericUserId = 0L;
        if (reqUserId != null) {
            numericUserId = reqUserId;
        } else if (reqId != null) {
            numericUserId = extractNumericUserId(reqId);
        }

        // 1. Check MongoDB user
        Users mongoUser = null;
        if (reqId != null) {
            mongoUser = usersRepository.findById(reqId).orElse(null);
        }
        if (mongoUser == null && reqEmail != null) {
            mongoUser = usersRepository.findByEmail(reqEmail).orElse(null);
        }
        if (mongoUser == null && numericUserId > 0) {
            String formattedId = String.format("BOT%05d", numericUserId);
            mongoUser = usersRepository.findById(formattedId).orElse(null);
        }

        if (mongoUser != null && numericUserId <= 0) {
            numericUserId = extractNumericUserId(mongoUser.getId());
        }

        // 2. Check MySQL user (users table)
        UserDetail existingUserDetail = null;
        if (numericUserId > 0) {
            existingUserDetail = findUserDetailById(numericUserId);
        }
        if (existingUserDetail == null && reqEmail != null) {
            existingUserDetail = findUserDetailByEmail(reqEmail);
            if (existingUserDetail != null) {
                numericUserId = existingUserDetail.getUserId();
            }
        }
        if (existingUserDetail == null && mongoUser != null && mongoUser.getEmail() != null && !mongoUser.getEmail().trim().isEmpty()) {
            existingUserDetail = findUserDetailByEmail(mongoUser.getEmail().trim().toLowerCase());
            if (existingUserDetail != null) {
                numericUserId = existingUserDetail.getUserId();
            }
        }

        // 3. Check MySQL login (login table)
        Login existingLogin = null;
        if (numericUserId > 0) {
            existingLogin = findLoginByUserId(numericUserId);
        }
        if (existingLogin == null && reqEmail != null) {
            existingLogin = findLoginByEmail(reqEmail);
            if (existingLogin != null && numericUserId <= 0) {
                numericUserId = existingLogin.getUserId();
            }
        }

        // Re-check MongoDB with MySQL user details if mongoUser was not found initially
        if (mongoUser == null && existingUserDetail != null) {
            mongoUser = usersRepository.findById(String.format("BOT%05d", existingUserDetail.getUserId())).orElse(null);
            if (mongoUser == null && existingUserDetail.getEmail() != null && !existingUserDetail.getEmail().trim().isEmpty()) {
                mongoUser = usersRepository.findByEmail(existingUserDetail.getEmail().trim().toLowerCase()).orElse(null);
            }
        }
        if (mongoUser == null && existingLogin != null) {
            mongoUser = usersRepository.findById(String.format("BOT%05d", existingLogin.getUserId())).orElse(null);
            if (mongoUser == null && existingLogin.getEmail() != null && !existingLogin.getEmail().trim().isEmpty()) {
                mongoUser = usersRepository.findByEmail(existingLogin.getEmail().trim().toLowerCase()).orElse(null);
            }
        }

        // Validation: at least one existing record or sufficient info to create
        if (mongoUser == null && existingUserDetail == null && existingLogin == null) {
            boolean hasEmail = reqEmail != null && !reqEmail.isEmpty();
            boolean hasName = request.getFirstName() != null && !request.getFirstName().trim().isEmpty();
            if (!hasEmail && !hasName) {
                throw new Exception("User not found. Please provide a valid id, userId, or email.");
            }
        }

        // Ensure numericUserId is determined
        if (numericUserId <= 0) {
            numericUserId = dbManager.nextLongPrimaryKey(UserDetail.class);
        }

        Date utilDate = new Date();
        Timestamp timestamp = new Timestamp(utilDate.getTime());
        Instant now = Instant.now();

        // Snapshots of original state for rollback
        Users originalMongoUser = cloneMongoUser(mongoUser);
        UserDetail originalUserDetail = cloneUserDetail(existingUserDetail);
        Login originalLogin = cloneLogin(existingLogin);

        boolean mongoMutated = false;
        boolean userDetailMutated = false;
        boolean loginMutated = false;

        String savedMongoId = (mongoUser != null && mongoUser.getId() != null && !mongoUser.getId().trim().isEmpty())
                ? mongoUser.getId().trim()
                : (reqId != null ? reqId : String.format("BOT%05d", numericUserId));
        Long savedLoginId = (existingLogin != null) ? existingLogin.getLoginId() : null;

        try {
            // 1. MongoDB users collection: if not exists create user record, else update
            if (mongoUser == null) {
                String firstName = request.getFirstName() != null && !request.getFirstName().trim().isEmpty()
                        ? request.getFirstName().trim()
                        : (existingUserDetail != null && existingUserDetail.getFirstName() != null ? existingUserDetail.getFirstName() : "");
                String lastName = request.getLastName() != null
                        ? request.getLastName().trim()
                        : (existingUserDetail != null && existingUserDetail.getLastName() != null ? existingUserDetail.getLastName() : "");
                String email = reqEmail != null
                        ? reqEmail
                        : (existingUserDetail != null && existingUserDetail.getEmail() != null ? existingUserDetail.getEmail().toLowerCase() : "");
                String avatarUrl = request.getAvatarUrl() != null
                        ? request.getAvatarUrl()
                        : (existingUserDetail != null && existingUserDetail.getImageURL() != null ? existingUserDetail.getImageURL() : "");

                String username;
                if (request.getUsername() != null && !request.getUsername().trim().isEmpty()) {
                    username = request.getUsername().trim();
                } else if (!lastName.isEmpty()) {
                    username = firstName + "_" + lastName;
                } else {
                    username = firstName;
                }

                String status;
                if (request.getStatus() != null && !request.getStatus().trim().isEmpty()) {
                    status = request.getStatus();
                } else if (request.getIsActive() != null) {
                    status = request.getIsActive() ? "ACTIVE" : "INACTIVE";
                } else if (existingUserDetail != null) {
                    status = existingUserDetail.isActive() ? "ACTIVE" : "INACTIVE";
                } else {
                    status = "ACTIVE";
                }

                mongoUser = Users.builder()
                        .id(savedMongoId)
                        .firstName(firstName)
                        .lastName(lastName)
                        .email(email)
                        .username(username)
                        .avatarUrl(avatarUrl)
                        .status(status)
                        .createdAt(now)
                        .updatedAt(now)
                        .build();

                mongoUser = usersRepository.save(mongoUser);
                mongoMutated = true;
                savedMongoId = mongoUser.getId();
                log.info("Created Users in MongoDB with id: {}", savedMongoId);
            } else {
                if (request.getFirstName() != null && !request.getFirstName().trim().isEmpty()) {
                    mongoUser.setFirstName(request.getFirstName().trim());
                }
                if (request.getLastName() != null) {
                    mongoUser.setLastName(request.getLastName().trim());
                }
                if (reqEmail != null) {
                    mongoUser.setEmail(reqEmail);
                }
                if (request.getUsername() != null && !request.getUsername().trim().isEmpty()) {
                    mongoUser.setUsername(request.getUsername().trim());
                } else if (request.getFirstName() != null || request.getLastName() != null) {
                    String first = mongoUser.getFirstName() != null ? mongoUser.getFirstName() : "";
                    String last = mongoUser.getLastName() != null ? mongoUser.getLastName() : "";
                    if (!last.isEmpty()) {
                        mongoUser.setUsername(first + "_" + last);
                    } else {
                        mongoUser.setUsername(first);
                    }
                }
                if (request.getAvatarUrl() != null) {
                    mongoUser.setAvatarUrl(request.getAvatarUrl());
                }
                if (request.getStatus() != null) {
                    mongoUser.setStatus(request.getStatus());
                } else if (request.getIsActive() != null) {
                    mongoUser.setStatus(request.getIsActive() ? "ACTIVE" : "INACTIVE");
                }
                mongoUser.setUpdatedAt(now);

                mongoUser = usersRepository.save(mongoUser);
                mongoMutated = true;
                savedMongoId = mongoUser.getId();
                log.info("Updated Users in MongoDB for id: {}", mongoUser.getId());
            }

            // 2. MySQL users table (UserDetail): if exists then update, else create new
            if (existingUserDetail != null) {
                if (request.getFirstName() != null && !request.getFirstName().trim().isEmpty()) {
                    existingUserDetail.setFirstName(request.getFirstName().trim());
                }
                if (request.getLastName() != null) {
                    existingUserDetail.setLastName(request.getLastName().trim());
                }
                if (request.getMobile() != null) {
                    existingUserDetail.setMobile(request.getMobile().trim());
                }
                if (reqEmail != null) {
                    existingUserDetail.setEmail(reqEmail);
                }
                if (request.getAvatarUrl() != null) {
                    existingUserDetail.setImageURL(request.getAvatarUrl());
                }
                if (request.getAddress() != null) {
                    existingUserDetail.setAddress(request.getAddress());
                }
                if (request.getCity() != null) {
                    existingUserDetail.setCity(request.getCity());
                }
                if (request.getState() != null) {
                    existingUserDetail.setState(request.getState());
                }
                if (request.getCountry() != null) {
                    existingUserDetail.setCountry(request.getCountry());
                }
                if (request.getPinCode() != null) {
                    existingUserDetail.setPinCode(request.getPinCode());
                }
                if (request.getGender() != null) {
                    existingUserDetail.setGender(request.getGender());
                }
                if (request.getIsActive() != null) {
                    existingUserDetail.setActive(request.getIsActive());
                } else if (request.getStatus() != null) {
                    existingUserDetail.setActive("ACTIVE".equalsIgnoreCase(request.getStatus()));
                }
                existingUserDetail.setUpdatedOn(timestamp);

                dbManager.save(existingUserDetail);
                userDetailMutated = true;
                log.info("Updated UserDetail in MySQL for userId: {}", existingUserDetail.getUserId());
            } else {
                String firstName = request.getFirstName() != null && !request.getFirstName().trim().isEmpty()
                        ? request.getFirstName().trim()
                        : (mongoUser != null && mongoUser.getFirstName() != null ? mongoUser.getFirstName() : "");
                String lastName = request.getLastName() != null
                        ? request.getLastName().trim()
                        : (mongoUser != null && mongoUser.getLastName() != null ? mongoUser.getLastName() : "");
                String email = reqEmail != null
                        ? reqEmail
                        : (mongoUser != null && mongoUser.getEmail() != null ? mongoUser.getEmail().toLowerCase() : "");
                String mobile = request.getMobile() != null ? request.getMobile().trim() : "";
                String imageURL = request.getAvatarUrl() != null
                        ? request.getAvatarUrl()
                        : (mongoUser != null && mongoUser.getAvatarUrl() != null ? mongoUser.getAvatarUrl() : "");

                boolean isActive;
                if (request.getIsActive() != null) {
                    isActive = request.getIsActive();
                } else if (request.getStatus() != null) {
                    isActive = "ACTIVE".equalsIgnoreCase(request.getStatus());
                } else if (mongoUser != null && mongoUser.getStatus() != null) {
                    isActive = "ACTIVE".equalsIgnoreCase(mongoUser.getStatus());
                } else {
                    isActive = true;
                }

                UserDetail newUserDetail = UserDetail.builder()
                        .userId(numericUserId)
                        .firstName(firstName)
                        .lastName(lastName)
                        .mobile(mobile)
                        .email(email)
                        .pinCode(request.getPinCode() != null ? request.getPinCode() : 0)
                        .roleId(1)
                        .isActive(isActive)
                        .imageURL(imageURL)
                        .address(request.getAddress() != null ? request.getAddress() : "")
                        .city(request.getCity() != null ? request.getCity() : "")
                        .state(request.getState() != null ? request.getState() : "")
                        .country(request.getCountry() != null ? request.getCountry() : "")
                        .gender(request.getGender() != null ? request.getGender() : "m")
                        .maritalStatus(true)
                        .createdBy(0L)
                        .updatedBy(0L)
                        .createdOn(timestamp)
                        .updatedOn(timestamp)
                        .build();

                dbManager.save(newUserDetail);
                existingUserDetail = newUserDetail;
                userDetailMutated = true;
                log.info("Saved UserDetail to MySQL with userId: {}", numericUserId);
            }

            // 3. MySQL login table (Login): if exists then update, else create new
            if (existingLogin != null) {
                if (reqEmail != null) {
                    existingLogin.setEmail(reqEmail);
                }
                if (request.getMobile() != null) {
                    existingLogin.setMobile(request.getMobile().trim());
                }
                if (request.getPassword() != null && !request.getPassword().trim().isEmpty()) {
                    existingLogin.setPassword(request.getPassword().trim());
                }
                if (request.getIsActive() != null) {
                    existingLogin.setIsActive(request.getIsActive());
                } else if (request.getStatus() != null) {
                    existingLogin.setIsActive("ACTIVE".equalsIgnoreCase(request.getStatus()));
                } else if (existingUserDetail != null) {
                    existingLogin.setIsActive(existingUserDetail.isActive());
                }
                existingLogin.setUpdatedOn(timestamp);

                dbManager.save(existingLogin);
                loginMutated = true;
                savedLoginId = existingLogin.getLoginId();
                log.info("Updated Login in MySQL for userId: {}", numericUserId);
            } else {
                long nextLoginId = dbManager.nextLongPrimaryKey(LoginDetail.class);
                String password = (request.getPassword() != null && !request.getPassword().trim().isEmpty())
                        ? request.getPassword().trim()
                        : generateRandomPassword(8);

                String email = (existingUserDetail != null && existingUserDetail.getEmail() != null)
                        ? existingUserDetail.getEmail()
                        : (reqEmail != null ? reqEmail : (mongoUser != null ? mongoUser.getEmail() : ""));
                String mobile = (existingUserDetail != null && existingUserDetail.getMobile() != null)
                        ? existingUserDetail.getMobile()
                        : (request.getMobile() != null ? request.getMobile().trim() : "");
                boolean isActive = (existingUserDetail != null) ? existingUserDetail.isActive() : true;

                Login login = Login.builder()
                        .loginId(nextLoginId)
                        .userId(numericUserId)
                        .createdBy(0L)
                        .updatedBy(0L)
                        .code("BOT")
                        .email(email)
                        .mobile(mobile)
                        .password(password)
                        .roleId(0)
                        .isAccountConfig(true)
                        .isActive(isActive)
                        .createdOn(timestamp)
                        .updatedOn(timestamp)
                        .build();

                dbManager.save(login);
                existingLogin = login;
                loginMutated = true;
                savedLoginId = nextLoginId;
                log.info("Saved Login to MySQL with loginId: {} for userId: {}", nextLoginId, numericUserId);
            }

            // 4. Verification of mandatory records in all 3 tables: login (MySQL), user (MySQL), users (MongoDB)
            Users verifiedMongoUser = usersRepository.findById(savedMongoId).orElse(null);
            UserDetail verifiedUserDetail = findUserDetailById(numericUserId);
            Login verifiedLogin = findLoginByUserId(numericUserId);

            if (verifiedMongoUser == null || verifiedUserDetail == null || verifiedLogin == null) {
                log.error("Mandatory table verification failed! users (MongoDB): {}, user (MySQL): {}, login (MySQL): {}",
                        verifiedMongoUser != null, verifiedUserDetail != null, verifiedLogin != null);

                rollbackUserChanges(
                        mongoMutated, originalMongoUser, savedMongoId,
                        userDetailMutated, originalUserDetail, numericUserId,
                        loginMutated, originalLogin, savedLoginId
                );

                List<String> missingTables = new ArrayList<>();
                if (verifiedLogin == null) {
                    missingTables.add("login (MySQL)");
                }
                if (verifiedUserDetail == null) {
                    missingTables.add("user (MySQL)");
                }
                if (verifiedMongoUser == null) {
                    missingTables.add("users (MongoDB)");
                }

                throw new Exception("Transaction rolled back: Mandatory record missing in table(s): " + String.join(", ", missingTables));
            }

            return verifiedMongoUser;
        } catch (Exception e) {
            log.error("Error updating user, undoing all changes: {}", e.getMessage(), e);
            rollbackUserChanges(
                    mongoMutated, originalMongoUser, savedMongoId,
                    userDetailMutated, originalUserDetail, numericUserId,
                    loginMutated, originalLogin, savedLoginId
            );
            throw new Exception("Error updating user (all changes undone): " + e.getMessage());
        }
    }
}
