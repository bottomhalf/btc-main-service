package bt.conference.config;

import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@Configuration
@EntityScan(basePackages = "bt.conference.entity")
@EnableJpaRepositories(basePackages = "bt.conference.jpa.repository")
public class JpaConfig {
}
