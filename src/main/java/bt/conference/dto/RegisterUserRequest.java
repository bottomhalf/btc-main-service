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
public class RegisterUserRequest {
    private String id;
    private Long userId;

    private Long organizationId;
    private String employeeCode;
    private String firstName;
    private String lastName;
    private String fatherName;
    private String motherName;
    private String email;
    private String mobile;
    private String alternateNumber;
    private String address;
    private String city;
    private Integer pinCode;
    private String state;
    private String country;
    private Integer roleId;
    private String designation;
    private Long departmentId;
    private String department;
    private Long reportingManagerId;
    private String joiningDate;
    private String employmentType;
    private Boolean isOrganizationAdmin;
    private String status;
    private String dateOfBirth;
    private String gender;
    private Boolean maritalStatus;
    private Integer religionId;
    private String nationality;
    private Boolean isActive;
    private String imageURL;
    private String avatarUrl;

    private String username;
    private String password;
    private String code;
    private Boolean isAccountConfig;
    private Boolean mfaEnabled;
}
