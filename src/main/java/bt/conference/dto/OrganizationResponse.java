package bt.conference.dto;

import bt.conference.entity.Organization;
import bt.conference.entity.OrganizationDetails;
import bt.conference.entity.OrganizationEmployeeIdPolicy;
import bt.conference.entity.OrganizationMeetingPolicy;
import bt.conference.entity.OrganizationSecuritySetting;
import bt.conference.entity.OrganizationSubscription;
import bt.conference.entity.Users;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
public class OrganizationResponse {

    private Long organizationId;
    private String organizationName;
    private String organizationCode;
    private String organizationType;
    private String industry;
    private String website;
    private String logoUrl;
    private String email;
    private String phoneNumber;
    private String countryCode;
    private String timezone;
    private String defaultLanguage;
    private String status;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;

    private OrganizationDetails details;
    private SubscriptionSummary subscription;
    private OrganizationEmployeeIdPolicy employeeIdPolicy;
    private OrganizationMeetingPolicy meetingPolicy;
    private OrganizationSecuritySetting securitySettings;
    private AdminSummary admin;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class SubscriptionSummary {
        private Long subscriptionId;
        private Long planId;
        private String planCode;
        private String subscriptionCode;
        private String status;
        private String billingCycle;
        private OffsetDateTime startDate;
        private OffsetDateTime trialEndDate;
        private OffsetDateTime currentPeriodStart;
        private OffsetDateTime currentPeriodEnd;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AdminSummary {
        private Long userId;
        private String employeeCode;
        private String firstName;
        private String lastName;
        private String email;
        private String mobile;
        private String status;
    }

    public static OrganizationResponse from(
            Organization org,
            OrganizationDetails details,
            OrganizationSubscription subscription,
            String planCode,
            OrganizationEmployeeIdPolicy employeeIdPolicy,
            OrganizationMeetingPolicy meetingPolicy,
            OrganizationSecuritySetting securitySettings,
            Users adminUser
    ) {
        SubscriptionSummary subSummary = null;
        if (subscription != null) {
            subSummary = SubscriptionSummary.builder()
                    .subscriptionId(subscription.getSubscriptionId())
                    .planId(subscription.getPlanId())
                    .planCode(planCode)
                    .subscriptionCode(subscription.getSubscriptionCode())
                    .status(subscription.getStatus())
                    .billingCycle(subscription.getBillingCycle())
                    .startDate(subscription.getStartDate())
                    .trialEndDate(subscription.getTrialEndDate())
                    .currentPeriodStart(subscription.getCurrentPeriodStart())
                    .currentPeriodEnd(subscription.getCurrentPeriodEnd())
                    .build();
        }

        AdminSummary adminSummary = null;
        if (adminUser != null) {
            adminSummary = AdminSummary.builder()
                    .userId(adminUser.getUserId())
                    .employeeCode(adminUser.getEmployeeCode())
                    .firstName(adminUser.getFirstName())
                    .lastName(adminUser.getLastName())
                    .email(adminUser.getEmail())
                    .mobile(adminUser.getMobile())
                    .status(adminUser.getStatus())
                    .build();
        }

        return OrganizationResponse.builder()
                .organizationId(org.getOrganizationId())
                .organizationName(org.getOrganizationName())
                .organizationCode(org.getOrganizationCode())
                .organizationType(org.getOrganizationType())
                .industry(org.getIndustry())
                .website(org.getWebsite())
                .logoUrl(org.getLogoUrl())
                .email(org.getEmail())
                .phoneNumber(org.getPhoneNumber())
                .countryCode(org.getCountryCode())
                .timezone(org.getTimezone())
                .defaultLanguage(org.getDefaultLanguage())
                .status(org.getStatus())
                .createdAt(org.getCreatedAt())
                .updatedAt(org.getUpdatedAt())
                .details(details)
                .subscription(subSummary)
                .employeeIdPolicy(employeeIdPolicy)
                .meetingPolicy(meetingPolicy)
                .securitySettings(securitySettings)
                .admin(adminSummary)
                .build();
    }
}
