package bt.conference.service;

import bt.conference.config.EmailProperties;
import bt.conference.model.KafkaEmailEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Year;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class EmailService {

    private static final Logger logger = LoggerFactory.getLogger(EmailService.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final EmailProperties emailProperties;
    private final String sendEmailTopic;
    private final ConcurrentHashMap<String, String> templateCache = new ConcurrentHashMap<>();

    public EmailService(
            KafkaTemplate<String, Object> kafkaTemplate,
            EmailProperties emailProperties,
            @Value("${kafka.topics.send-email:send-email}") String sendEmailTopic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.emailProperties = emailProperties;
        this.sendEmailTopic = sendEmailTopic;
    }

    /**
     * Builds the pre-built HTML onboarding email with the newly registered user's
     * profile details and temporary password, then publishes a {@link KafkaEmailEvent}
     * to the configured Kafka topic.
     */
    public void sendOnboardingEmail(
            String recipientEmail,
            String userId,
            String firstName,
            String lastName,
            String mobile,
            String username,
            String temporaryPassword
    ) {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            logger.warn("Recipient email is empty; skipping onboarding email for userId={}", userId);
            return;
        }
        if (temporaryPassword == null || temporaryPassword.isBlank()) {
            logger.warn("Temporary password is empty; skipping onboarding email for userId={}", userId);
            return;
        }

        String trimmedEmail = recipientEmail.trim();
        String bodyHtml = renderOnboardingEmailHtml(
                trimmedEmail, userId, firstName, lastName, mobile, username, temporaryPassword);
        String subject = resolveSubject(firstName, lastName);

        publishTemplatedEmail(
                userId,
                trimmedEmail,
                emailProperties.getTitle(),
                subject,
                bodyHtml,
                "Onboarding email to " + trimmedEmail
        );
    }

    /**
     * Builds the pre-built HTML organization onboarding email with workspace details,
     * subscription plan, and primary administrator credentials, then publishes a
     * {@link KafkaEmailEvent} to the configured Kafka topic.
     */
    public void sendOrganizationOnboardingEmail(
            String recipientEmail,
            String organizationName,
            String organizationCode,
            String organizationType,
            String organizationStatus,
            String timezone,
            String defaultLanguage,
            String planCode,
            String billingCycle,
            String subscriptionStatus,
            String adminEmployeeCode,
            String adminFirstName,
            String adminLastName,
            String adminEmail,
            String adminMobile,
            String adminUsername,
            String adminPassword
    ) {
        if (recipientEmail == null || recipientEmail.isBlank()) {
            logger.warn("Recipient email is empty; skipping organization onboarding email for orgCode={}", organizationCode);
            return;
        }

        String trimmedEmail = recipientEmail.trim();
        String bodyHtml = renderOrganizationOnboardingEmailHtml(
                organizationName,
                organizationCode,
                organizationType,
                organizationStatus,
                timezone,
                defaultLanguage,
                planCode,
                billingCycle,
                subscriptionStatus,
                adminEmployeeCode,
                adminFirstName,
                adminLastName,
                adminEmail != null && !adminEmail.isBlank() ? adminEmail.trim() : trimmedEmail,
                adminMobile,
                adminUsername,
                adminPassword
        );
        String subject = resolveOrgSubject(organizationName, organizationCode);
        String title = (emailProperties.getOrgTitle() != null && !emailProperties.getOrgTitle().isBlank())
                ? emailProperties.getOrgTitle()
                : emailProperties.getTitle();

        publishTemplatedEmail(
                organizationCode,
                trimmedEmail,
                title,
                subject,
                bodyHtml,
                "Organization onboarding email for " + organizationCode + " to " + trimmedEmail
        );
    }

    /**
     * Renders the pre-built HTML organization onboarding email template with workspace,
     * subscription, and primary administrator credentials.
     */
    public String renderOrganizationOnboardingEmailHtml(
            String organizationName,
            String organizationCode,
            String organizationType,
            String organizationStatus,
            String timezone,
            String defaultLanguage,
            String planCode,
            String billingCycle,
            String subscriptionStatus,
            String adminEmployeeCode,
            String adminFirstName,
            String adminLastName,
            String adminEmail,
            String adminMobile,
            String adminUsername,
            String adminPassword
    ) {
        String orgPath = (emailProperties.getOrgTemplatePath() != null && !emailProperties.getOrgTemplatePath().isBlank())
                ? emailProperties.getOrgTemplatePath().trim()
                : "templates/organization-onboarding-email.html";
        String templateHtml = loadTemplate(orgPath);

        Map<String, String> tokens = new HashMap<>();
        tokens.put("{{BRAND_NAME}}", escapeHtml(nullToEmpty(emailProperties.getBrandName())));
        tokens.put("{{ORG_NAME}}", escapeHtml(nonEmptyOrDash(organizationName)));
        tokens.put("{{ORG_CODE}}", escapeHtml(nonEmptyOrDash(organizationCode)));
        tokens.put("{{ORG_TYPE}}", escapeHtml(nonEmptyOrDash(organizationType)));
        tokens.put("{{ORG_STATUS}}", escapeHtml(nonEmptyOrDash(organizationStatus)));
        tokens.put("{{TIMEZONE}}", escapeHtml(nonEmptyOrDash(timezone)));
        tokens.put("{{DEFAULT_LANGUAGE}}", escapeHtml(nonEmptyOrDash(defaultLanguage)));
        tokens.put("{{PLAN_CODE}}", escapeHtml(nonEmptyOrDash(planCode)));
        tokens.put("{{BILLING_CYCLE}}", escapeHtml(nonEmptyOrDash(billingCycle)));
        tokens.put("{{SUBSCRIPTION_STATUS}}", escapeHtml(nonEmptyOrDash(subscriptionStatus)));
        tokens.put("{{ADMIN_FULL_NAME}}", escapeHtml(resolveFullName(adminFirstName, adminLastName)));
        tokens.put("{{ADMIN_EMPLOYEE_CODE}}", escapeHtml(nonEmptyOrDash(adminEmployeeCode)));
        tokens.put("{{ADMIN_USERNAME}}", escapeHtml(nonEmptyOrDash(adminUsername)));
        tokens.put("{{ADMIN_EMAIL}}", escapeHtml(nonEmptyOrDash(adminEmail)));
        tokens.put("{{ADMIN_MOBILE}}", escapeHtml(nonEmptyOrDash(adminMobile)));
        tokens.put("{{ADMIN_PASSWORD}}", escapeHtml(nonEmptyOrDash(adminPassword)));
        tokens.put("{{LOGIN_URL}}", escapeHtml(sanitizeLink(emailProperties.getLoginUrl())));
        tokens.put("{{SUPPORT_EMAIL}}", escapeHtml(nullToEmpty(emailProperties.getSupportEmail())));
        tokens.put("{{CURRENT_YEAR}}", String.valueOf(Year.now().getValue()));
        return applyTokens(templateHtml, tokens);
    }

    /**
     * Renders the pre-built HTML onboarding email template with all user details
     * and the temporary password.
     */
    public String renderOnboardingEmailHtml(
            String recipientEmail,
            String userId,
            String firstName,
            String lastName,
            String mobile,
            String username,
            String temporaryPassword
    ) {
        String templateHtml = loadTemplate(emailProperties.getTemplatePath());
        Map<String, String> tokens = buildOnboardingTokens(
                recipientEmail, userId, firstName, lastName, mobile, username, temporaryPassword);
        return applyTokens(templateHtml, tokens);
    }

    private Map<String, String> buildOnboardingTokens(
            String recipientEmail,
            String userId,
            String firstName,
            String lastName,
            String mobile,
            String username,
            String temporaryPassword
    ) {
        String fullName = resolveFullName(firstName, lastName);
        Map<String, String> tokens = new HashMap<>();
        tokens.put("{{BRAND_NAME}}", escapeHtml(nullToEmpty(emailProperties.getBrandName())));
        tokens.put("{{FULL_NAME}}", escapeHtml(fullName));
        tokens.put("{{FIRST_NAME}}", escapeHtml(nullToEmpty(firstName).trim()));
        tokens.put("{{LAST_NAME}}", escapeHtml(nullToEmpty(lastName).trim()));
        tokens.put("{{USER_ID}}", escapeHtml(nonEmptyOrDash(userId)));
        tokens.put("{{USERNAME}}", escapeHtml(nonEmptyOrDash(username)));
        tokens.put("{{EMAIL}}", escapeHtml(nonEmptyOrDash(recipientEmail)));
        tokens.put("{{MOBILE}}", escapeHtml(nonEmptyOrDash(mobile)));
        tokens.put("{{STATUS}}", "ACTIVE");
        tokens.put("{{TEMPORARY_PASSWORD}}", escapeHtml(nullToEmpty(temporaryPassword)));
        tokens.put("{{LOGIN_URL}}", escapeHtml(sanitizeLink(emailProperties.getLoginUrl())));
        tokens.put("{{SUPPORT_EMAIL}}", escapeHtml(nullToEmpty(emailProperties.getSupportEmail())));
        tokens.put("{{CURRENT_YEAR}}", String.valueOf(Year.now().getValue()));
        return tokens;
    }

    private String resolveSubject(String firstName, String lastName) {
        String subject = emailProperties.getOnboardingSubject();
        if (subject == null || subject.isBlank()) {
            subject = "Welcome to {{BRAND_NAME}}! Your Account Details & Temporary Password";
        }
        return subject
                .replace("{{BRAND_NAME}}", nullToEmpty(emailProperties.getBrandName()))
                .replace("{{FULL_NAME}}", resolveFullName(firstName, lastName));
    }

    private String resolveOrgSubject(String orgName, String orgCode) {
        String subject = emailProperties.getOrgOnboardingSubject();
        if (subject == null || subject.isBlank()) {
            subject = "Welcome {{ORG_NAME}} ({{ORG_CODE}}) to {{BRAND_NAME}}! Organization & Admin Credentials";
        }
        return subject
                .replace("{{BRAND_NAME}}", nullToEmpty(emailProperties.getBrandName()))
                .replace("{{ORG_NAME}}", nonEmptyOrDash(orgName))
                .replace("{{ORG_CODE}}", nonEmptyOrDash(orgCode));
    }

    private void publishTemplatedEmail(
            String key,
            String recipientEmail,
            String title,
            String subject,
            String bodyHtml,
            String label
    ) {
        KafkaEmailEvent payload = KafkaEmailEvent.builder()
                .To(List.of(recipientEmail))
                .From(emailProperties.getFrom())
                .Title(title)
                .Subject(subject)
                .FierhubToken(emailProperties.getFierhubToken())
                .Body(bodyHtml)
                .build();

        publishToKafka(key, payload, label);
    }

    private String loadTemplate(String templatePath) {
        String path = (templatePath != null && !templatePath.isBlank())
                ? templatePath.trim()
                : "templates/onboarding-welcome-email.html";
        return templateCache.computeIfAbsent(path, p -> {
            ClassPathResource resource = new ClassPathResource(p);
            try (InputStream in = resource.getInputStream()) {
                return new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to load email template from classpath: " + p, ex);
            }
        });
    }

    private boolean publishToKafka(String key, KafkaEmailEvent payload, String label) {
        if (kafkaTemplate == null) {
            logger.warn("KafkaTemplate is not configured; skipping {}", label);
            return false;
        }
        if (sendEmailTopic == null || sendEmailTopic.isBlank()) {
            logger.warn("Kafka send-email topic is not configured; skipping {}", label);
            return false;
        }
        try {
            String messageKey = (key != null && !key.isBlank()) ? key : "onboarding";
            kafkaTemplate.send(sendEmailTopic, messageKey, payload);
            logger.info("Published Kafka email event to topic [{}]: {}", sendEmailTopic, label);
            return true;
        } catch (Exception ex) {
            logger.warn("Failed to publish Kafka email event to topic [{}] for {}: {}",
                    sendEmailTopic, label, ex.getMessage());
            return false;
        }
    }

    private static String applyTokens(String template, Map<String, String> tokens) {
        String rendered = template;
        for (Map.Entry<String, String> entry : tokens.entrySet()) {
            rendered = rendered.replace(entry.getKey(), entry.getValue());
        }
        return rendered;
    }

    private static String resolveFullName(String firstName, String lastName) {
        String first = firstName != null ? firstName.trim() : "";
        String last = lastName != null ? lastName.trim() : "";
        if (!first.isEmpty() && !last.isEmpty()) {
            return first + " " + last;
        }
        if (!first.isEmpty()) {
            return first;
        }
        return !last.isEmpty() ? last : "User";
    }

    private static String nonEmptyOrDash(String value) {
        return (value != null && !value.trim().isEmpty()) ? value.trim() : "-";
    }

    private static String nullToEmpty(String value) {
        return value != null ? value : "";
    }

    private static String sanitizeLink(String link) {
        if (link == null) {
            return "#";
        }
        String trimmed = link.trim();
        String lower = trimmed.toLowerCase();
        if (trimmed.isEmpty() || lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("vbscript:")) {
            return "#";
        }
        return trimmed;
    }

    private static String escapeHtml(String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(input.length() + 16);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            switch (c) {
                case '&' -> sb.append("&amp;");
                case '<' -> sb.append("&lt;");
                case '>' -> sb.append("&gt;");
                case '"' -> sb.append("&quot;");
                case '\'' -> sb.append("&#39;");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }
}
