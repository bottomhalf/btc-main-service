package bt.conference.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "email")
@Data
public class EmailProperties {

    private String brandName = "Confeet";
    private String from = "info@hiringbell.com";
    private String title = "Confeet Account Onboarding";
    private String supportEmail = "info@bottomhalf.in";
    private String loginUrl = "#";
    private String onboardingSubject = "Welcome to Confeet! Your Account Details & Temporary Password";
    private String templatePath = "templates/onboarding-welcome-email.html";
    private String orgTitle = "Confeet Organization Onboarding";
    private String orgOnboardingSubject = "Welcome {{ORG_NAME}} ({{ORG_CODE}}) to {{BRAND_NAME}}! Your Organization & Admin Credentials";
    private String orgTemplatePath = "templates/organization-onboarding-email.html";
    private String fierhubToken = "";
}
