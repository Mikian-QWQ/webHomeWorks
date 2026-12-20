import com.example.classmgmt.Application;
import com.example.classmgmt.classmanage.service.ClassService;
import java.io.*;
import java.net.URI;
import java.util.UUID;
import java.time.*;
import java.util.concurrent.*;
import java.util.regex.Pattern;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import com.example.classmgmt.user.GithubClient;
import org.springframework.context.annotation.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

// Launched only by run.py. Test data is supplied over stdin, never over HTTP.
public class Fixture {
    static final BlockingQueue<String> inbox = new LinkedBlockingQueue<>();
    static volatile long seconds;

    @Configuration(proxyBeanMethods = false)
    public static class Offline {
        @Bean Clock clock() {
            return new Clock() {
                public Instant instant() { return Instant.now().plusSeconds(seconds); }
                public ZoneId getZone() { return ZoneOffset.UTC; }
                public Clock withZone(ZoneId zone) { return Clock.offset(Clock.system(zone), Duration.ofSeconds(seconds)); }
            };
        }
        @Bean @Primary JavaMailSenderImpl offlineMail() {
            var mail = new JavaMailSenderImpl() {
                @Override public void send(SimpleMailMessage... messages) {
                    var match = Pattern.compile("[0-9]{6}").matcher(messages[0].getText());
                    if (!match.find()) throw new AssertionError("Missing verification code");
                    inbox.add(match.group());
                }
            };
            mail.setUsername("offline@example.org");
            mail.setPassword(UUID.randomUUID().toString());
            return mail;
        }

        @Bean @Primary GithubClient simulated() {
            return new GithubClient() {
                public boolean available() { return true; }
                public Device start() {
                    return new Device(UUID.randomUUID().toString(), "TEST-ONLY", "https://github.com/login/device", 60, 2);
                }
                public Result poll(String deviceCode) { return new Result(null, new Identity(10001, "example")); }
                public URI authorize(String state, String challenge) {
                    return URI.create("/api/auth/github/callback?code=sample&state=" + state);
                }
                public Identity callback(String code, String verifier) { return new Identity(10001, "example"); }
            };
        }
    }

    public static void main(String[] args) throws Exception {
        try (var app = (ServletWebServerApplicationContext) SpringApplication.run(new Class<?>[]{Application.class, Offline.class}, args)) {
            System.out.println("READY " + app.getWebServer().getPort());
            var input = new BufferedReader(new InputStreamReader(System.in));
            for (String command; (command = input.readLine()) != null;) {
                switch (command) {
                    case "join" -> {
                        app.getBean(ClassService.class).addMember(1L, 2L);
                        System.out.println("JOINED");
                    }
                    case "receive" -> System.out.println("INBOX " + inbox.poll(4, TimeUnit.SECONDS));
                    case "advance" -> { seconds += 61; System.out.println("ADVANCED"); }
                }
            }
        }
    }
}
