import com.example.classmgmt.Application;
import com.example.classmgmt.classmanage.service.ClassService;
import java.io.*;
import java.net.URI;
import java.util.UUID;
import com.example.classmgmt.user.GithubClient;
import org.springframework.context.annotation.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;

// Launched only by run.py. Test data is supplied over stdin, never over HTTP.
public class Fixture {
    @Configuration(proxyBeanMethods = false)
    public static class Offline {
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
            if ("join".equals(input.readLine())) {
                app.getBean(ClassService.class).addMember(1L, 2L);
                System.out.println("JOINED");
                input.readLine();
            }
        }
    }
}
