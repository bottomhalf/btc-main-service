package bt.conference.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class OrganizationRequest {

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

    private String planCode;
    private String billingCycle;

    private AdminRequest admin;
    private OrganizationDetailsRequest details;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AdminRequest {
        private String firstName;
        private String lastName;
        private String email;
        private String mobile;
        private String password;
        private String username;
        private String avatarUrl;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class OrganizationDetailsRequest {
        private String legalName;
        private String registrationNumber;
        private String taxIdentificationNumber;
        private String gstNumber;
        private String addressLine1;
        private String addressLine2;
        private String city;
        private String state;
        private String postalCode;
        private String country;
        private String billingEmail;
        private String supportEmail;
        private String description;
    }
}
