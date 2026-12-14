package bt.conference.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fierhub.database.annotations.Column;
import com.fierhub.database.annotations.Id;
import com.fierhub.database.annotations.Table;
import com.fierhub.database.annotations.Transient;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
@Table(name = "login")
public class LoginDetail {

    @Id
    @Column(name = "loginId")
    private String loginId;

    @Column(name = "userId")
    private String userId;

    @Column(name = "code")
    private String code;

    @Column(name = "email")
    private String email;

    @Column(name = "password")
    private String password;

    @Transient
    private Boolean isActive;

    @Transient
    private Long organizationId;

    @Column(name = "firstName")
    private String firstName;

    @Column(name = "lastName")
    private String lastName;

    @Column(name = "mobile")
    private String mobile;

    @Transient
    private String designation;

    @Transient
    private Long departmentId;

    @Transient
    private Long reportingManagerId;

    @Transient
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate joiningDate;

    @Transient
    private String employmentType;

    @Transient
    private Boolean isOrganizationAdmin;

    @Transient
    private String gender;
}
