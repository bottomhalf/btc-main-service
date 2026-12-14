package bt.conference.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "organization_subscriptions", schema = "public")
public class OrganizationSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"subscriptionId\"")
    private Long subscriptionId;

    @Column(name = "\"organizationId\"", nullable = false)
    private Long organizationId;

    @Column(name = "\"planId\"", nullable = false)
    private Long planId;

    @Column(name = "\"subscriptionCode\"", unique = true, length = 100)
    private String subscriptionCode;

    @Column(name = "status", nullable = false, length = 30)
    private String status;

    @Column(name = "\"billingCycle\"", length = 20)
    private String billingCycle;

    @Column(name = "\"startDate\"", nullable = false)
    private OffsetDateTime startDate;

    @Column(name = "\"trialEndDate\"")
    private OffsetDateTime trialEndDate;

    @Column(name = "\"currentPeriodStart\"")
    private OffsetDateTime currentPeriodStart;

    @Column(name = "\"currentPeriodEnd\"")
    private OffsetDateTime currentPeriodEnd;

    @Column(name = "\"cancellationDate\"")
    private OffsetDateTime cancellationDate;

    @Column(name = "\"cancelledAt\"")
    private OffsetDateTime cancelledAt;

    @Column(name = "\"autoRenew\"", nullable = false)
    private Boolean autoRenew;

    @Column(name = "\"customPrice\"", precision = 14, scale = 2)
    private BigDecimal customPrice;

    @Column(name = "currency", nullable = false, length = 5)
    private String currency;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;

    @Column(name = "\"updatedAt\"", nullable = false)
    private OffsetDateTime updatedAt;
}
