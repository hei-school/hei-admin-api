package school.hei.haapi.conf;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The server clock, injected so that the time-dependent rules can be tested. */
@Configuration
public class ClockConf {
  @Bean
  public Clock clock() {
    return Clock.systemUTC();
  }
}
