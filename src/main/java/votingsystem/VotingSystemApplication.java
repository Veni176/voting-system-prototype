package votingsystem;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point. Spring Boot scans the {@code votingsystem} package and its sub-packages. */
@SpringBootApplication
public class VotingSystemApplication {
    public static void main(String[] args) {
        SpringApplication.run(VotingSystemApplication.class, args);
    }
}
