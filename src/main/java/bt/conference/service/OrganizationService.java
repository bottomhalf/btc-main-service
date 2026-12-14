package bt.conference.service;

import bt.conference.dto.OrganizationRequest;
import bt.conference.dto.OrganizationResponse;
import bt.conference.dto.PagedResponse;
import bt.conference.entity.*;
import bt.conference.jpa.repository.*;
import bt.conference.repository.UsersRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrganizationService {

    private static final Set<String> VALID_ORG_STATUSES = Set.of("PENDING", "ACTIVE", "SUSPENDED", "INACTIVE", "DELETED");
    private static final Set<String> VALID_BILLING_CYCLES = Set.of("MONTHLY", "YEARLY", "CUSTOM");
    private static final Pattern ORG_CODE_PATTERN = Pattern.compile("^[A-Z0-9_-]{2,50}$");
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L}][\\p{L} .'-]*$");
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern MOBILE_PATTERN = Pattern.compile("^\\+?[0-9]{10,15}$");

    private final OrganizationRepository organizationRepository;
    private final OrganizationDetailsRepository organizationDetailsRepository;
    private final OrganizationEmployeeIdPolicyRepository employeeIdPolicyRepository;
    private final OrganizationEmployeeIdHistoryRepository employeeIdHistoryRepository;
    private final OrganizationRoleRepository organizationRoleRepository;
    private final OrganizationUserRoleRepository organizationUserRoleRepository;
    private final SubscriptionPlanRepository subscriptionPlanRepository;
    private final OrganizationSubscriptionRepository organizationSubscriptionRepository;
    private final OrganizationMeetingPolicyRepository meetingPolicyRepository;
    private final OrganizationSecuritySettingRepository securitySettingRepository;
    private final CalendarsRepository calendarRepository;
    private final UsersJpaRepository usersJpaRepository;
    private final LoginRepository loginRepository;
    private final UsersRepository mongoUsersRepository;
    private final TransactionTemplate transactionTemplate;
    private final EmailService emailService;

    /**
     * Creates a new organization along with its details, employee ID policy, default roles,
     * meeting/security policies, subscription plan, optional admin user (PostgreSQL + MongoDB),
     * and publishes an onboarding email event for the admin.
     */
    public OrganizationResponse createOrganization(OrganizationRequest request) throws Exception {
        ValidatedCreateInput input = validateCreateRequest(request);

        if (organizationRepository.existsByOrganizationCodeIgnoreCase(input.organizationCode())) {
            throw new IllegalArgumentException("Organization already exists with code: " + input.organizationCode());
        }
        if (input.admin() != null) {
            ensureAdminDoesNotExist(input.admin().email(), input.admin().mobile());
        }

        OffsetDateTime nowUtc = OffsetDateTime.now(ZoneOffset.UTC);
        LocalDateTime nowLocal = LocalDateTime.now();
        Instant nowInstant = Instant.now();

        AtomicReference<String> savedMongoAdminIdRef = new AtomicReference<>();

        try {
            OrganizationResponse response = transactionTemplate.execute(status -> {
                Organization org = Organization.builder()
                        .organizationName(input.organizationName())
                        .organizationCode(input.organizationCode())
                        .organizationType(input.organizationType())
                        .industry(input.industry())
                        .website(input.website())
                        .logoUrl(input.logoUrl())
                        .email(input.email())
                        .phoneNumber(input.phoneNumber())
                        .countryCode(input.countryCode())
                        .timezone(input.timezone())
                        .defaultLanguage(input.defaultLanguage())
                        .status(input.status())
                        .createdAt(nowUtc)
                        .updatedAt(nowUtc)
                        .build();
                org = organizationRepository.save(org);
                long orgId = org.getOrganizationId();

                OrganizationDetails details = buildOrganizationDetails(orgId, org.getOrganizationName(), input, nowUtc);
                details = organizationDetailsRepository.save(details);

                OrganizationEmployeeIdPolicy idPolicy = buildEmployeeIdPolicy(
                        orgId, input.organizationCode(), input.admin() != null, nowUtc);
                idPolicy = employeeIdPolicyRepository.save(idPolicy);

                OrganizationMeetingPolicy meetingPolicy = meetingPolicyRepository.save(
                        defaultMeetingPolicy(orgId, nowUtc));
                OrganizationSecuritySetting securitySetting = securitySettingRepository.save(
                        defaultSecuritySetting(orgId, nowUtc));

                OrganizationRole adminRole = seedDefaultRoles(orgId);

                OrganizationSubscription subscription = null;
                String resolvedPlanCode = null;
                if (input.planCode() != null) {
                    SubscriptionPlan plan = resolveOrCreatePlan(input.planCode(), input.billingCycle(), nowUtc);
                    resolvedPlanCode = plan.getPlanCode();
                    subscription = createSubscription(orgId, plan, input.billingCycle(), nowUtc);
                }

                Users savedAdminUser = null;
                if (input.admin() != null) {
                    String employeeCode = formatEmployeeCode(idPolicy.getPrefix(), idPolicy.getNumericLength(), 1L);
                    savedAdminUser = createAdminUser(
                            org, adminRole, employeeCode, input.admin(), nowLocal, nowUtc, nowInstant, savedMongoAdminIdRef);
                }

                return OrganizationResponse.from(
                        org, details, subscription, resolvedPlanCode, idPolicy, meetingPolicy, securitySetting, savedAdminUser);
            });

            if (response == null) {
                throw new IllegalStateException("Organization creation transaction returned null");
            }

            String notificationRecipient = input.admin() != null ? input.admin().email() : response.getEmail();
            if (notificationRecipient != null && !notificationRecipient.isBlank()) {
                OrganizationResponse.SubscriptionSummary sub = response.getSubscription();
                OrganizationResponse.AdminSummary adminSummary = response.getAdmin();
                emailService.sendOrganizationOnboardingEmail(
                        notificationRecipient,
                        response.getOrganizationName(),
                        response.getOrganizationCode(),
                        response.getOrganizationType(),
                        response.getStatus(),
                        response.getTimezone(),
                        response.getDefaultLanguage(),
                        sub != null ? sub.getPlanCode() : null,
                        sub != null ? sub.getBillingCycle() : null,
                        sub != null ? sub.getStatus() : null,
                        adminSummary != null ? adminSummary.getEmployeeCode() : null,
                        input.admin() != null ? input.admin().firstName() : null,
                        input.admin() != null ? input.admin().lastName() : null,
                        input.admin() != null ? input.admin().email() : response.getEmail(),
                        input.admin() != null ? input.admin().mobile() : response.getPhoneNumber(),
                        input.admin() != null ? input.admin().username() : null,
                        input.admin() != null ? input.admin().password() : null
                );
            }

            return response;
        } catch (Exception ex) {
            String savedMongoId = savedMongoAdminIdRef.get();
            if (savedMongoId != null) {
                try {
                    mongoUsersRepository.deleteById(savedMongoId);
                    log.warn("Reverted MongoDB admin user {} after organization creation failure", savedMongoId);
                } catch (Exception rollbackEx) {
                    log.error("Failed to revert MongoDB admin user " + savedMongoId, rollbackEx);
                }
            }
            if (ex instanceof IllegalArgumentException) {
                throw ex;
            }
            throw new Exception("Failed to create organization: " + ex.getMessage(), ex);
        }
    }

    public PagedResponse<OrganizationResponse> getAllOrganizations(
            int pageNumber, int pageSize, String status, String searchTerm) {
        int safePage = Math.max(1, pageNumber);
        int safeSize = Math.min(Math.max(1, pageSize), 100);
        Pageable pageable = PageRequest.of(safePage - 1, safeSize, Sort.by(Sort.Direction.DESC, "organizationId"));

        String normalizedStatus = (status != null && !status.trim().isEmpty())
                ? validateStatus(status)
                : null;
        String normalizedTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : null;

        Page<Organization> page = organizationRepository.searchActiveOrganizations(
                normalizedStatus, normalizedTerm, pageable);

        List<OrganizationResponse> items = page.getContent().stream()
                .map(this::assembleSummaryResponse)
                .toList();

        return PagedResponse.of(items, page.getTotalElements(), safePage, safeSize);
    }

    public OrganizationResponse getOrganizationById(Long organizationId) {
        Organization org = findActiveOrganization(organizationId);
        return assembleFullResponse(org);
    }

    public OrganizationResponse getOrganizationByCode(String organizationCode) {
        if (organizationCode == null || organizationCode.trim().isEmpty()) {
            throw new IllegalArgumentException("Organization code is required");
        }
        Organization org = organizationRepository
                .findByOrganizationCodeIgnoreCaseAndDeletedAtIsNull(organizationCode.trim())
                .orElseThrow(() -> new IllegalArgumentException("Organization not found with code: " + organizationCode));
        return assembleFullResponse(org);
    }

    public OrganizationResponse updateOrganization(Long organizationId, OrganizationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request body cannot be null");
        }
        OrganizationResponse updated = transactionTemplate.execute(status -> {
            Organization org = findActiveOrganization(organizationId);
            OffsetDateTime nowUtc = OffsetDateTime.now(ZoneOffset.UTC);

            if (request.getOrganizationName() != null && !request.getOrganizationName().trim().isEmpty()) {
                String name = request.getOrganizationName().trim();
                if (name.length() > 250) {
                    throw new IllegalArgumentException("Organization name must not exceed 250 characters");
                }
                org.setOrganizationName(name);
            }
            if (request.getOrganizationCode() != null && !request.getOrganizationCode().trim().isEmpty()) {
                String code = normalizeOrganizationCode(request.getOrganizationCode());
                if (organizationRepository.existsByOrganizationCodeIgnoreCaseAndOrganizationIdNot(code, organizationId)) {
                    throw new IllegalArgumentException("Organization already exists with code: " + code);
                }
                org.setOrganizationCode(code);
            }
            if (request.getOrganizationType() != null) {
                org.setOrganizationType(trimToNull(request.getOrganizationType(), 50));
            }
            if (request.getIndustry() != null) {
                org.setIndustry(trimToNull(request.getIndustry(), 100));
            }
            if (request.getWebsite() != null) {
                org.setWebsite(trimToNull(request.getWebsite(), 250));
            }
            if (request.getLogoUrl() != null) {
                org.setLogoUrl(trimToNull(request.getLogoUrl(), 2000));
            }
            if (request.getEmail() != null) {
                String orgEmail = trimToNull(request.getEmail(), 250);
                if (orgEmail != null && !EMAIL_PATTERN.matcher(orgEmail).matches()) {
                    throw new IllegalArgumentException("Organization email format is invalid");
                }
                org.setEmail(orgEmail != null ? orgEmail.toLowerCase(Locale.ROOT) : null);
            }
            if (request.getPhoneNumber() != null) {
                org.setPhoneNumber(trimToNull(request.getPhoneNumber(), 30));
            }
            if (request.getCountryCode() != null) {
                org.setCountryCode(trimToNull(request.getCountryCode(), 5));
            }
            if (request.getTimezone() != null && !request.getTimezone().trim().isEmpty()) {
                org.setTimezone(request.getTimezone().trim());
            }
            if (request.getDefaultLanguage() != null && !request.getDefaultLanguage().trim().isEmpty()) {
                org.setDefaultLanguage(request.getDefaultLanguage().trim());
            }
            if (request.getStatus() != null && !request.getStatus().trim().isEmpty()) {
                String validatedStatus = validateStatus(request.getStatus());
                if ("DELETED".equals(validatedStatus)) {
                    org.setDeletedAt(nowUtc);
                }
                org.setStatus(validatedStatus);
            }

            org.setUpdatedAt(nowUtc);
            org = organizationRepository.save(org);

            if (request.getDetails() != null) {
                OrganizationDetails details = organizationDetailsRepository.findById(organizationId)
                        .orElseGet(() -> OrganizationDetails.builder()
                                .organizationId(organizationId)
                                .createdAt(nowUtc)
                                .build());
                applyDetailsFields(details, request.getDetails(), org.getOrganizationName());
                details.setUpdatedAt(nowUtc);
                organizationDetailsRepository.save(details);
            }

            if (request.getPlanCode() != null && !request.getPlanCode().trim().isEmpty()) {
                String planCode = request.getPlanCode().trim().toUpperCase(Locale.ROOT);
                String billingCycle = normalizeBillingCycle(request.getBillingCycle());
                SubscriptionPlan plan = resolveOrCreatePlan(planCode, billingCycle, nowUtc);
                OrganizationSubscription existingSub = organizationSubscriptionRepository
                        .findCurrentByOrganizationId(organizationId)
                        .orElse(null);
                if (existingSub != null) {
                    existingSub.setPlanId(plan.getPlanId());
                    existingSub.setBillingCycle(billingCycle);
                    existingSub.setUpdatedAt(nowUtc);
                    organizationSubscriptionRepository.save(existingSub);
                } else {
                    createSubscription(organizationId, plan, billingCycle, nowUtc);
                }
            }

            return assembleFullResponse(org);
        });
        if (updated == null) {
            throw new IllegalStateException("Failed to update organization: " + organizationId);
        }
        return updated;
    }

    public OrganizationResponse updateOrganizationStatus(Long organizationId, String status) {
        if (status == null || status.trim().isEmpty()) {
            throw new IllegalArgumentException("Status is required");
        }
        String validatedStatus = validateStatus(status);
        return transactionTemplate.execute(tx -> {
            Organization org = findActiveOrganization(organizationId);
            OffsetDateTime nowUtc = OffsetDateTime.now(ZoneOffset.UTC);
            org.setStatus(validatedStatus);
            org.setUpdatedAt(nowUtc);
            if ("DELETED".equals(validatedStatus)) {
                org.setDeletedAt(nowUtc);
            }
            organizationRepository.save(org);
            return assembleFullResponse(org);
        });
    }

    public void deleteOrganization(Long organizationId) {
        transactionTemplate.executeWithoutResult(tx -> {
            Organization org = findActiveOrganization(organizationId);
            OffsetDateTime nowUtc = OffsetDateTime.now(ZoneOffset.UTC);
            org.setStatus("DELETED");
            org.setDeletedAt(nowUtc);
            org.setUpdatedAt(nowUtc);
            organizationRepository.save(org);
        });
    }

    private Organization findActiveOrganization(Long organizationId) {
        if (organizationId == null || organizationId <= 0) {
            throw new IllegalArgumentException("Valid organizationId is required");
        }
        return organizationRepository.findByOrganizationIdAndDeletedAtIsNull(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization not found with id: " + organizationId));
    }

    private OrganizationResponse assembleSummaryResponse(Organization org) {
        OrganizationSubscription sub = organizationSubscriptionRepository
                .findCurrentByOrganizationId(org.getOrganizationId())
                .orElse(null);
        String planCode = resolvePlanCode(sub);
        return OrganizationResponse.from(org, null, sub, planCode, null, null, null, null);
    }

    private OrganizationResponse assembleFullResponse(Organization org) {
        Long orgId = org.getOrganizationId();
        OrganizationDetails details = organizationDetailsRepository.findById(orgId).orElse(null);
        OrganizationSubscription sub = organizationSubscriptionRepository
                .findCurrentByOrganizationId(orgId)
                .orElse(null);
        String planCode = resolvePlanCode(sub);
        OrganizationEmployeeIdPolicy idPolicy = employeeIdPolicyRepository.findByOrganizationId(orgId).orElse(null);
        OrganizationMeetingPolicy meetingPolicy = meetingPolicyRepository.findByOrganizationId(orgId).orElse(null);
        OrganizationSecuritySetting securitySetting = securitySettingRepository.findByOrganizationId(orgId).orElse(null);
        Users adminUser = usersJpaRepository.findFirstByOrganizationIdAndIsOrganizationAdminTrue(orgId).orElse(null);
        return OrganizationResponse.from(
                org, details, sub, planCode, idPolicy, meetingPolicy, securitySetting, adminUser);
    }

    private String resolvePlanCode(OrganizationSubscription sub) {
        if (sub == null || sub.getPlanId() == null) {
            return null;
        }
        return subscriptionPlanRepository.findById(sub.getPlanId())
                .map(SubscriptionPlan::getPlanCode)
                .orElse(null);
    }

    private Users createAdminUser(
            Organization org,
            OrganizationRole adminRole,
            String employeeCode,
            ValidatedAdmin admin,
            LocalDateTime nowLocal,
            OffsetDateTime nowUtc,
            Instant nowInstant,
            AtomicReference<String> savedMongoAdminIdRef
    ) {
        long orgId = org.getOrganizationId();
        Users pgAdminUser = Users.builder()
                .organizationId(orgId)
                .employeeCode(employeeCode)
                .firstName(admin.firstName())
                .lastName(admin.lastName())
                .email(admin.email())
                .mobile(admin.mobile())
                .pinCode(0)
                .roleId(1)
                .isOrganizationAdmin(true)
                .status("ACTIVE")
                .gender("m")
                .maritalStatus(false)
                .isActive(true)
                .imageURL(admin.avatarUrl())
                .createdBy(0L)
                .updatedBy(0L)
                .createdOn(nowLocal)
                .updatedOn(nowLocal)
                .build();
        pgAdminUser = usersJpaRepository.save(pgAdminUser);
        long adminUserId = pgAdminUser.getUserId();

        employeeIdHistoryRepository.save(OrganizationEmployeeIdHistory.builder()
                .organizationId(orgId)
                .userId(adminUserId)
                .employeeCode(employeeCode)
                .assignedAt(nowUtc)
                .status("ACTIVE")
                .build());

        Date nowDate = Date.from(nowInstant);
        String loginCode = org.getOrganizationCode().length() > 5
                ? org.getOrganizationCode().substring(0, 5)
                : org.getOrganizationCode();
        loginRepository.save(Login.builder()
                .userId(adminUserId)
                .organizationId(orgId)
                .email(admin.email())
                .mobile(admin.mobile())
                .password(admin.password())
                .roleId(0)
                .isAccountConfig(true)
                .isActive(true)
                .code(loginCode)
                .failedLoginAttempts(0)
                .mfaEnabled(false)
                .passwordUpdatedAt(nowUtc)
                .createdBy(0L)
                .updatedBy(0L)
                .createdOn(nowDate)
                .updatedOn(nowDate)
                .build());

        organizationUserRoleRepository.save(OrganizationUserRole.builder()
                .userId(adminUserId)
                .roleId(adminRole.getRoleId())
                .assignedAt(nowUtc)
                .assignedBy(adminUserId)
                .build());

        calendarRepository.save(Calendars.builder()
                .organizationId(orgId)
                .ownerUserId(adminUserId)
                .calendarName("My Calendar")
                .calendarType("PERSONAL")
                .colorHex("#6366f1")
                .timezone(org.getTimezone())
                .isDefault(true)
                .isPublic(false)
                .isActive(true)
                .createdAt(nowUtc)
                .updatedAt(nowUtc)
                .build());

        if (mongoUsersRepository.existsById(employeeCode)) {
            throw new IllegalArgumentException("Admin user already exists in MongoDB with id: " + employeeCode);
        }

        Users mongoUser = Users.builder()
                .id(employeeCode)
                .firstName(admin.firstName())
                .lastName(admin.lastName())
                .email(admin.email())
                .username(admin.username())
                .avatarUrl(admin.avatarUrl())
                .status("ACTIVE")
                .createdAt(nowInstant)
                .updatedAt(nowInstant)
                .build();
        Users savedMongo = mongoUsersRepository.save(mongoUser);
        savedMongoAdminIdRef.set(savedMongo.getId());

        return pgAdminUser;
    }

    private OrganizationRole seedDefaultRoles(long orgId) {
        OrganizationRole orgAdmin = organizationRoleRepository.save(OrganizationRole.builder()
                .organizationId(orgId)
                .roleName("Organization Admin")
                .roleCode("ORG_ADMIN")
                .description("Full administrative access to the organization")
                .isSystemRole(true)
                .isActive(true)
                .build());
        organizationRoleRepository.save(OrganizationRole.builder()
                .organizationId(orgId)
                .roleName("Manager")
                .roleCode("MANAGER")
                .description("Manage meetings and team schedules")
                .isSystemRole(true)
                .isActive(true)
                .build());
        organizationRoleRepository.save(OrganizationRole.builder()
                .organizationId(orgId)
                .roleName("Employee")
                .roleCode("EMPLOYEE")
                .description("Standard organization member")
                .isSystemRole(true)
                .isActive(true)
                .build());
        organizationRoleRepository.save(OrganizationRole.builder()
                .organizationId(orgId)
                .roleName("Guest")
                .roleCode("GUEST")
                .description("Limited guest access")
                .isSystemRole(true)
                .isActive(true)
                .build());
        return orgAdmin;
    }

    private SubscriptionPlan resolveOrCreatePlan(String planCode, String billingCycle, OffsetDateTime nowUtc) {
        return subscriptionPlanRepository.findByPlanCodeIgnoreCase(planCode)
                .orElseGet(() -> subscriptionPlanRepository.save(SubscriptionPlan.builder()
                        .planName(planCode)
                        .planCode(planCode)
                        .description(planCode + " subscription plan")
                        .billingCycle(billingCycle)
                        .price(BigDecimal.ZERO)
                        .currency("INR")
                        .trialDays(14)
                        .isActive(true)
                        .createdAt(nowUtc)
                        .build()));
    }

    private OrganizationSubscription createSubscription(
            long orgId, SubscriptionPlan plan, String billingCycle, OffsetDateTime nowUtc) {
        int trialDays = plan.getTrialDays() != null ? plan.getTrialDays() : 0;
        String subStatus = trialDays > 0 ? "TRIAL" : "ACTIVE";
        OffsetDateTime periodEnd = "YEARLY".equals(billingCycle)
                ? nowUtc.plusYears(1)
                : nowUtc.plusMonths(1);
        OffsetDateTime trialEnd = trialDays > 0 ? nowUtc.plusDays(trialDays) : null;

        return organizationSubscriptionRepository.save(OrganizationSubscription.builder()
                .organizationId(orgId)
                .planId(plan.getPlanId())
                .subscriptionCode("SUB-" + orgId + "-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase(Locale.ROOT))
                .status(subStatus)
                .billingCycle(billingCycle)
                .startDate(nowUtc)
                .trialEndDate(trialEnd)
                .currentPeriodStart(nowUtc)
                .currentPeriodEnd(periodEnd)
                .autoRenew(true)
                .currency(plan.getCurrency() != null ? plan.getCurrency() : "INR")
                .createdAt(nowUtc)
                .updatedAt(nowUtc)
                .build());
    }

    private OrganizationDetails buildOrganizationDetails(
            long orgId, String orgName, ValidatedCreateInput input, OffsetDateTime nowUtc) {
        OrganizationDetails details = OrganizationDetails.builder()
                .organizationId(orgId)
                .legalName(orgName)
                .billingEmail(input.admin() != null ? input.admin().email() : input.email())
                .supportEmail(input.email())
                .createdAt(nowUtc)
                .updatedAt(nowUtc)
                .build();
        if (input.details() != null) {
            applyDetailsFields(details, input.details(), orgName);
        }
        return details;
    }

    private void applyDetailsFields(
            OrganizationDetails details,
            OrganizationRequest.OrganizationDetailsRequest req,
            String fallbackLegalName
    ) {
        if (req.getLegalName() != null) {
            details.setLegalName(trimToNull(req.getLegalName(), 250));
        } else if (details.getLegalName() == null) {
            details.setLegalName(fallbackLegalName);
        }
        if (req.getRegistrationNumber() != null) details.setRegistrationNumber(trimToNull(req.getRegistrationNumber(), 100));
        if (req.getTaxIdentificationNumber() != null) details.setTaxIdentificationNumber(trimToNull(req.getTaxIdentificationNumber(), 100));
        if (req.getGstNumber() != null) details.setGstNumber(trimToNull(req.getGstNumber(), 30));
        if (req.getAddressLine1() != null) details.setAddressLine1(trimToNull(req.getAddressLine1(), 250));
        if (req.getAddressLine2() != null) details.setAddressLine2(trimToNull(req.getAddressLine2(), 250));
        if (req.getCity() != null) details.setCity(trimToNull(req.getCity(), 100));
        if (req.getState() != null) details.setState(trimToNull(req.getState(), 100));
        if (req.getPostalCode() != null) details.setPostalCode(trimToNull(req.getPostalCode(), 20));
        if (req.getCountry() != null) details.setCountry(trimToNull(req.getCountry(), 100));
        if (req.getBillingEmail() != null) details.setBillingEmail(trimToNull(req.getBillingEmail(), 250));
        if (req.getSupportEmail() != null) details.setSupportEmail(trimToNull(req.getSupportEmail(), 250));
        if (req.getDescription() != null) details.setDescription(trimToNull(req.getDescription(), 2000));
    }

    private OrganizationEmployeeIdPolicy buildEmployeeIdPolicy(
            long orgId, String orgCode, boolean adminCreated, OffsetDateTime nowUtc) {
        String prefix = orgCode.length() <= 20 ? orgCode : orgCode.substring(0, 20);
        int prefixLength = prefix.length();
        int numericLength = Math.max(5, 8 - prefixLength);
        int totalLength = prefixLength + numericLength;

        return OrganizationEmployeeIdPolicy.builder()
                .organizationId(orgId)
                .generationType("SEQUENTIAL")
                .prefix(prefix)
                .prefixLength(prefixLength)
                .numericLength(numericLength)
                .totalLength(totalLength)
                .startNumber(1L)
                .nextNumber(adminCreated ? 2L : 1L)
                .separator("")
                .allowManualAssignment(false)
                .isActive(true)
                .createdAt(nowUtc)
                .updatedAt(nowUtc)
                .build();
    }

    private OrganizationMeetingPolicy defaultMeetingPolicy(long orgId, OffsetDateTime nowUtc) {
        return OrganizationMeetingPolicy.builder()
                .organizationId(orgId)
                .allowExternalParticipants(true)
                .allowGuestAccess(true)
                .requireAuthentication(false)
                .waitingRoomEnabled(false)
                .recordingAllowed(true)
                .recordingRequiresAdmin(false)
                .screenSharingAllowed(true)
                .chatEnabled(true)
                .privateChatEnabled(true)
                .allowParticipantUnmute(true)
                .allowParticipantVideo(true)
                .allowMeetingTranscription(false)
                .maxParticipants(100)
                .maxMeetingDurationMinutes(240)
                .maxConcurrentMeetings(10)
                .defaultRecordingRetentionDays(90)
                .defaultMeetingVisibility("ORGANIZATION")
                .updatedAt(nowUtc)
                .build();
    }

    private OrganizationSecuritySetting defaultSecuritySetting(long orgId, OffsetDateTime nowUtc) {
        return OrganizationSecuritySetting.builder()
                .organizationId(orgId)
                .enforceMfa(false)
                .enforceSso(false)
                .sessionTimeoutMinutes(480)
                .allowPersonalEmail(true)
                .ipRestrictionEnabled(false)
                .createdAt(nowUtc)
                .updatedAt(nowUtc)
                .build();
    }

    private String formatEmployeeCode(String prefix, int numericLength, long sequenceNumber) {
        return (prefix != null ? prefix : "") + String.format("%0" + numericLength + "d", sequenceNumber);
    }

    private ValidatedCreateInput validateCreateRequest(OrganizationRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("Request body cannot be null");
        }
        if (request.getOrganizationName() == null || request.getOrganizationName().trim().isEmpty()) {
            throw new IllegalArgumentException("organizationName is required");
        }
        String orgName = request.getOrganizationName().trim();
        if (orgName.length() > 250) {
            throw new IllegalArgumentException("organizationName must not exceed 250 characters");
        }

        String orgCode = normalizeOrganizationCode(request.getOrganizationCode());
        String orgType = trimToNull(request.getOrganizationType(), 50);
        String industry = trimToNull(request.getIndustry(), 100);
        String website = trimToNull(request.getWebsite(), 250);
        String logoUrl = trimToNull(request.getLogoUrl(), 2000);
        String orgEmail = trimToNull(request.getEmail(), 250);
        if (orgEmail != null) {
            orgEmail = orgEmail.toLowerCase(Locale.ROOT);
            if (!EMAIL_PATTERN.matcher(orgEmail).matches()) {
                throw new IllegalArgumentException("Organization email address format is invalid");
            }
        }
        String phoneNumber = trimToNull(request.getPhoneNumber(), 30);
        String countryCode = trimToNull(request.getCountryCode(), 5);
        String timezone = (request.getTimezone() != null && !request.getTimezone().trim().isEmpty())
                ? request.getTimezone().trim()
                : "Asia/Kolkata";
        String defaultLanguage = (request.getDefaultLanguage() != null && !request.getDefaultLanguage().trim().isEmpty())
                ? request.getDefaultLanguage().trim()
                : "en";
        String status = (request.getStatus() != null && !request.getStatus().trim().isEmpty())
                ? validateStatus(request.getStatus())
                : "ACTIVE";

        String planCode = (request.getPlanCode() != null && !request.getPlanCode().trim().isEmpty())
                ? request.getPlanCode().trim().toUpperCase(Locale.ROOT)
                : null;
        String billingCycle = normalizeBillingCycle(request.getBillingCycle());

        ValidatedAdmin validatedAdmin = request.getAdmin() != null ? validateAdmin(request.getAdmin()) : null;
        if (orgEmail == null && validatedAdmin != null) {
            orgEmail = validatedAdmin.email();
        }
        if (phoneNumber == null && validatedAdmin != null) {
            phoneNumber = validatedAdmin.mobile();
        }

        return new ValidatedCreateInput(
                orgName, orgCode, orgType, industry, website, logoUrl,
                orgEmail, phoneNumber, countryCode, timezone, defaultLanguage, status,
                planCode, billingCycle, validatedAdmin, request.getDetails()
        );
    }

    private ValidatedAdmin validateAdmin(OrganizationRequest.AdminRequest admin) {
        String firstName = validateNameField(admin.getFirstName(), "Admin firstName");
        String lastName = validateNameField(admin.getLastName(), "Admin lastName");

        if (admin.getEmail() == null || admin.getEmail().trim().isEmpty()) {
            throw new IllegalArgumentException("Admin email is required");
        }
        String email = admin.getEmail().trim().toLowerCase(Locale.ROOT);
        if (email.length() > 150 || !EMAIL_PATTERN.matcher(email).matches()) {
            throw new IllegalArgumentException("Admin email address format is invalid");
        }

        if (admin.getMobile() == null || admin.getMobile().trim().isEmpty()) {
            throw new IllegalArgumentException("Admin mobile is required");
        }
        String mobile = admin.getMobile().trim().replaceAll("[\\s\\-()]", "");
        if (mobile.length() > 50 || !MOBILE_PATTERN.matcher(mobile).matches()) {
            throw new IllegalArgumentException("Admin mobile is invalid (expected 10 to 15 digits, optional leading +)");
        }

        String password;
        if (admin.getPassword() != null && !admin.getPassword().trim().isEmpty()) {
            password = admin.getPassword().trim();
            if (password.length() > 100) {
                throw new IllegalArgumentException("Admin password must not exceed 100 characters");
            }
        } else {
            password = generateRandomPassword(10);
        }

        String username = (admin.getUsername() != null && !admin.getUsername().trim().isEmpty())
                ? admin.getUsername().trim()
                : firstName + "_" + lastName;
        String avatarUrl = admin.getAvatarUrl() != null ? admin.getAvatarUrl().trim() : "";

        return new ValidatedAdmin(firstName, lastName, email, mobile, password, username, avatarUrl);
    }

    private void ensureAdminDoesNotExist(String email, String mobile) {
        if (usersJpaRepository.existsByEmailIgnoreCase(email) || loginRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("Admin user already exists with email: " + email);
        }
        if (usersJpaRepository.existsByMobile(mobile)) {
            throw new IllegalArgumentException("Admin user already exists with mobile: " + mobile);
        }
        if (mongoUsersRepository.findByEmail(email).isPresent()) {
            throw new IllegalArgumentException("Admin user already exists in MongoDB with email: " + email);
        }
    }

    private String validateNameField(String rawValue, String label) {
        if (rawValue == null || rawValue.trim().isEmpty()) {
            throw new IllegalArgumentException(label + " is required");
        }
        String value = rawValue.trim();
        if (value.length() > 150) {
            throw new IllegalArgumentException(label + " must not exceed 150 characters");
        }
        if (!NAME_PATTERN.matcher(value).matches()) {
            throw new IllegalArgumentException(label + " contains invalid characters");
        }
        return value;
    }

    private String normalizeOrganizationCode(String rawCode) {
        if (rawCode == null || rawCode.trim().isEmpty()) {
            throw new IllegalArgumentException("organizationCode is required");
        }
        String code = rawCode.trim().toUpperCase(Locale.ROOT);
        if (!ORG_CODE_PATTERN.matcher(code).matches()) {
            throw new IllegalArgumentException(
                    "organizationCode must be 2 to 50 uppercase alphanumeric, underscore, or hyphen characters");
        }
        return code;
    }

    private String validateStatus(String rawStatus) {
        String normalized = rawStatus.trim().toUpperCase(Locale.ROOT);
        if (!VALID_ORG_STATUSES.contains(normalized)) {
            throw new IllegalArgumentException("Invalid organization status: " + rawStatus);
        }
        return normalized;
    }

    private String normalizeBillingCycle(String rawCycle) {
        if (rawCycle == null || rawCycle.trim().isEmpty()) {
            return "MONTHLY";
        }
        String normalized = rawCycle.trim().toUpperCase(Locale.ROOT);
        if (!VALID_BILLING_CYCLES.contains(normalized)) {
            throw new IllegalArgumentException("Invalid billingCycle (allowed: MONTHLY, YEARLY, CUSTOM)");
        }
        return normalized;
    }

    private String trimToNull(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() <= maxLen ? trimmed : trimmed.substring(0, maxLen);
    }

    private String generateRandomPassword(int length) {
        String chars = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789";
        SecureRandom rnd = new SecureRandom();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(chars.charAt(rnd.nextInt(chars.length())));
        }
        return sb.toString();
    }

    private record ValidatedAdmin(
            String firstName,
            String lastName,
            String email,
            String mobile,
            String password,
            String username,
            String avatarUrl
    ) {}

    private record ValidatedCreateInput(
            String organizationName,
            String organizationCode,
            String organizationType,
            String industry,
            String website,
            String logoUrl,
            String email,
            String phoneNumber,
            String countryCode,
            String timezone,
            String defaultLanguage,
            String status,
            String planCode,
            String billingCycle,
            ValidatedAdmin admin,
            OrganizationRequest.OrganizationDetailsRequest details
    ) {}
}
