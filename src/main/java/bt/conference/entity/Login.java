package bt.conference.entity;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fierhub.database.annotations.Column;
import com.fierhub.database.annotations.Id;
import com.fierhub.database.annotations.Table;
import com.fierhub.database.annotations.Transient;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Temporal;
import jakarta.persistence.TemporalType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;
import java.util.Date;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "login")
@Builder
@Entity
@jakarta.persistence.Table(name = "login", schema = "public")
public class Login {

    @Id
    @Column(name = "loginId")
    @jakarta.persistence.Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @jakarta.persistence.Column(name = "\"loginId\"")
    private Long loginId;

    @Column(name = "userId")
    @jakarta.persistence.Column(name = "\"userId\"")
    private Long userId;

    @Transient
    @jakarta.persistence.Column(name = "\"organizationId\"")
    private Long organizationId;

    @Column(name = "email")
    @jakarta.persistence.Column(name = "email", length = 150)
    private String email;

    @Column(name = "mobile")
    @jakarta.persistence.Column(name = "mobile", length = 50)
    private String mobile;

    @Column(name = "password")
    @jakarta.persistence.Column(name = "password", length = 100)
    private String password;

    @Column(name = "deviceId")
    @jakarta.persistence.Column(name = "\"deviceId\"", length = 500)
    private String deviceId;

    @Column(name = "roleId")
    @jakarta.persistence.Column(name = "\"roleId\"")
    private Integer roleId;

    @Column(name = "isAccountConfig")
    @jakarta.persistence.Column(name = "\"isAccountConfig\"")
    private Boolean isAccountConfig;

    @Column(name = "isActive")
    @jakarta.persistence.Column(name = "\"isActive\"")
    private Boolean isActive;

    @Column(name = "refreshToken")
    @jakarta.persistence.Column(name = "\"refreshToken\"", columnDefinition = "text")
    private String refreshToken;

    @Column(name = "code")
    @jakarta.persistence.Column(name = "code", nullable = false, length = 5)
    private String code;

    @Transient
    @jakarta.persistence.Column(name = "\"failedLoginAttempts\"", nullable = false)
    private Integer failedLoginAttempts;

    @Transient
    @jakarta.persistence.Column(name = "\"lockedUntil\"")
    private OffsetDateTime lockedUntil;

    @Transient
    @jakarta.persistence.Column(name = "\"lastLoginAt\"")
    private OffsetDateTime lastLoginAt;

    @Transient
    @jakarta.persistence.Column(name = "\"mfaEnabled\"", nullable = false)
    private Boolean mfaEnabled;

    @Transient
    @jakarta.persistence.Column(name = "\"mfaSecretEncrypted\"", columnDefinition = "text")
    private String mfaSecretEncrypted;

    @Transient
    @jakarta.persistence.Column(name = "\"passwordUpdatedAt\"")
    private OffsetDateTime passwordUpdatedAt;

    @Column(name = "createdBy")
    @jakarta.persistence.Column(name = "\"createdBy\"")
    private Long createdBy;

    @Column(name = "updatedBy")
    @jakarta.persistence.Column(name = "\"updatedBy\"")
    private Long updatedBy;

    @Column(name = "createdOn")
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    @Temporal(TemporalType.TIMESTAMP)
    @jakarta.persistence.Column(name = "\"createdOn\"")
    private Date createdOn;

    @Column(name = "updatedOn")
    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    @Temporal(TemporalType.TIMESTAMP)
    @jakarta.persistence.Column(name = "\"updatedOn\"")
    private Date updatedOn;
}
