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
public class UpdateUserRequest {
    private String id;              // MongoDB user ID, e.g. "BOT00001"
    private Long userId;            // Mandatory PostgreSQL numeric user ID, e.g. 1
    private Long organizationId;    // Mandatory organization ID
    private String employeeCode;    // Mandatory employee code, e.g. "BOT00001"
    private String firstName;
    private String lastName;
    private String fatherName;
    private String motherName;
    private String email;
    private String mobile;
    private String alternateNumber;
    private String username;
    private String avatarUrl;
    private String imageURL;
    private String status;          // "ACTIVE", "INACTIVE", etc.
    private String password;        // Optional new password
    private String code;
    private Integer roleId;
    private String designation;
    private Long departmentId;
    private String department;
    private Long reportingManagerId;
    private String joiningDate;
    private String employmentType;
    private Boolean isOrganizationAdmin;
    private String dateOfBirth;
    private String gender;
    private Boolean maritalStatus;
    private Integer religionId;
    private String nationality;
    private String address;
    private String city;
    private String state;
    private String country;
    private Integer pinCode;
    private Boolean isActive;
    private Boolean isAccountConfig;
    private Boolean mfaEnabled;
}
