import java.nio.charset.StandardCharsets;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
// B-only preparation utility. Password enters on stdin and never on the command line.
class Fixture {
  public static void main(String[] args) throws Exception {
    String password = new String(System.in.readAllBytes(), StandardCharsets.UTF_8).strip();
    System.out.print(new BCryptPasswordEncoder().encode(password));
  }
}
