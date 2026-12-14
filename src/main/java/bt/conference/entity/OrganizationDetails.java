package bt.conference.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "organization_details", schema = "public")
public class OrganizationDetails {

    @Id
    @Column(name = "\"organizationId\"")
    private Long organizationId;

    @Column(name = "\"legalName\"", length = 250)
    private String legalName;

    @Column(name = "\"registrationNumber\"", length = 100)
    private String registrationNumber;

    @Column(name = "\"taxIdentificationNumber\"", length = 100)
    private String taxIdentificationNumber;

    @Column(name = "\"gstNumber\"", length = 30)
    private String gstNumber;

    @Column(name = "\"addressLine1\"", length = 250)
    private String addressLine1;

    @Column(name = "\"addressLine2\"", length = 250)
    private String addressLine2;

    @Column(name = "city", length = 100)
    private String city;

    @Column(name = "state", length = 100)
    private String state;

    @Column(name = "\"postalCode\"", length = 20)
    private String postalCode;

    @Column(name = "country", length = 100)
    private String country;

    @Column(name = "\"billingEmail\"", length = 250)
    private String billingEmail;

    @Column(name = "\"supportEmail\"", length = 250)
    private String supportEmail;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;
}
