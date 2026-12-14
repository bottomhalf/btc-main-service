package bt.conference.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LoginResponse {
    String loginId;
    String email;
    String userId;
    String firstName;
    String lastName;
    String mobile;
    String token;
    String code;
    Boolean isActive;
    Long organizationId;
    String designation;
    Long departmentId;
    Long reportingManagerId;
    @JsonFormat(pattern = "yyyy-MM-dd")
    LocalDate joiningDate;
    String employmentType;
    Boolean isOrganizationAdmin;
    String gender;
}
