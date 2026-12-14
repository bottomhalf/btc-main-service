package bt.conference.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Document(collection = "users")
@Entity
@Table(name = "users", schema = "public")
public class Users {

    @Id
    @jakarta.persistence.Transient
    private String id;

    @Field("avatarUrl")
    @jakarta.persistence.Transient
    private String avatarUrl;

    @Field("createdAt")
    @jakarta.persistence.Transient
    private Instant createdAt;

    @Field("email")
    @Column(name = "email", length = 150)
    private String email;

    @Field("firstName")
    @Column(name = "\"firstName\"", length = 150)
    private String firstName;

    @Field("lastName")
    @Column(name = "\"lastName\"", length = 150)
    private String lastName;

    @Field("status")
    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Field("updatedAt")
    @jakarta.persistence.Transient
    private Instant updatedAt;

    @Field("username")
    @jakarta.persistence.Transient
    private String username;

    @Transient
    @jakarta.persistence.Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"userId\"")
    private Long userId;

    @Transient
    @Column(name = "\"organizationId\"")
    private Long organizationId;

    @Transient
    @Column(name = "\"employeeCode\"", length = 50)
    private String employeeCode;

    @Transient
    @Column(name = "\"fatherName\"", length = 250)
    private String fatherName;

    @Transient
    @Column(name = "\"motherName\"", length = 250)
    private String motherName;

    @Transient
    @Column(name = "mobile", length = 50)
    private String mobile;

    @Transient
    @Column(name = "\"alternateNumber\"", length = 50)
    private String alternateNumber;

    @Transient
    @Column(name = "address", length = 255)
    private String address;

    @Transient
    @Column(name = "city", length = 150)
    private String city;

    @Transient
    @Column(name = "\"pinCode\"")
    private Integer pinCode;

    @Transient
    @Column(name = "state", length = 150)
    private String state;

    @Transient
    @Column(name = "country", length = 150)
    private String country;

    @Transient
    @Column(name = "\"roleId\"")
    private Integer roleId;

    @Transient
    @Column(name = "designation", length = 150)
    private String designation;

    @Transient
    @Column(name = "\"departmentId\"")
    private Long departmentId;

    @Transient
    @Column(name = "\"reportingManagerId\"")
    private Long reportingManagerId;

    @Transient
    @Column(name = "\"joiningDate\"")
    private LocalDate joiningDate;

    @Transient
    @Column(name = "\"employmentType\"", length = 30)
    private String employmentType;

    @Transient
    @Column(name = "\"isOrganizationAdmin\"", nullable = false)
    private Boolean isOrganizationAdmin;

    @Transient
    @Column(name = "\"dateOfBirth\"")
    private LocalDate dateOfBirth;

    @Transient
    @Column(name = "gender", length = 5)
    private String gender;

    @Transient
    @Column(name = "\"maritalStatus\"")
    private Boolean maritalStatus;

    @Transient
    @Column(name = "\"religionId\"")
    private Integer religionId;

    @Transient
    @Column(name = "nationality", length = 100)
    private String nationality;

    @Transient
    @Column(name = "\"isActive\"")
    private Boolean isActive;

    @Transient
    @Column(name = "\"imageURL\"", length = 250)
    private String imageURL;

    @Transient
    @Column(name = "\"createdBy\"")
    private Long createdBy;

    @Transient
    @Column(name = "\"updatedBy\"")
    private Long updatedBy;

    @Transient
    @Column(name = "\"createdOn\"")
    private LocalDateTime createdOn;

    @Transient
    @Column(name = "\"updatedOn\"")
    private LocalDateTime updatedOn;

    @Transient
    @Column(name = "\"deletedAt\"")
    private OffsetDateTime deletedAt;
}
