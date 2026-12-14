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
@Table(name = "subscription_plans", schema = "public")
public class SubscriptionPlan {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "\"planId\"")
    private Long planId;

    @Column(name = "\"planName\"", nullable = false, length = 100)
    private String planName;

    @Column(name = "\"planCode\"", nullable = false, unique = true, length = 50)
    private String planCode;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "\"billingCycle\"", nullable = false, length = 20)
    private String billingCycle;

    @Column(name = "price", nullable = false, precision = 14, scale = 2)
    private BigDecimal price;

    @Column(name = "currency", nullable = false, length = 5)
    private String currency;

    @Column(name = "\"trialDays\"", nullable = false)
    private Integer trialDays;

    @Column(name = "\"isActive\"", nullable = false)
    private Boolean isActive;

    @Column(name = "\"createdAt\"", nullable = false)
    private OffsetDateTime createdAt;
}
