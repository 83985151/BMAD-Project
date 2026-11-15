import java.sql.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/** 显式本机夹具CLI，不加入应用源码、启动过程或HTTP接口。密码仅从标准输入接收。 */
class Story32Accounts {
    public static void main(String[] args) {
        try {
            String url = System.getenv("DB_URL");
            if (url == null || !url.matches("jdbc:mysql://127\\.0\\.0\\.1:[0-9]+/club_events\\?.*"))
                throw new IllegalArgumentException();
            var passwords = new LinkedHashMap<String,String>();
            try (var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
                for (String line; (line = input.readLine()) != null;) {
                    var pair = line.split("\t", -1);
                    if (pair.length != 2 || !pair[0].matches("q14_p0[1-6]_r[12]|s32_seed_[1-4]")
                            || !pair[1].matches("[A-F0-9]{64}") || passwords.put(pair[0], pair[1]) != null)
                        throw new IllegalArgumentException();
                }
            }
            if (passwords.size() != 16) throw new IllegalArgumentException();
            try (var db = DriverManager.getConnection(url, System.getenv("DB_USERNAME"), System.getenv("DB_PASSWORD"))) {
                try (var q = db.createStatement(); var r = q.executeQuery("SELECT owner_id FROM s32_fixture_owner")) {
                    if (!r.next() || !Objects.equals(r.getString(1), System.getenv("S32_OWNER_ID")) || r.next())
                        throw new IllegalStateException();
                }
                var encoder = new BCryptPasswordEncoder();
                db.setAutoCommit(false);
                try {
                    for (var entry : passwords.entrySet()) {
                        if (args.length == 1 && args[0].equals("verify")) {
                            try (var q = db.prepareStatement("SELECT password_hash,role_code,account_status FROM app_user WHERE username=?")) {
                                q.setString(1, entry.getKey());
                                try (var r = q.executeQuery()) {
                                    if (!r.next() || !encoder.matches(entry.getValue(), r.getString(1))
                                            || !r.getString(2).equals("STUDENT") || !r.getString(3).equals("ACTIVE"))
                                        throw new IllegalStateException();
                                }
                            }
                        } else {
                            try (var q = db.prepareStatement("INSERT INTO app_user(username,password_hash,role_code) VALUES (?,?,'STUDENT')")) {
                                q.setString(1, entry.getKey()); q.setString(2, encoder.encode(entry.getValue())); q.executeUpdate();
                            }
                        }
                    }
                    db.commit();
                } catch (Exception e) { db.rollback(); throw e; }
            }
            System.out.println("16个隔离学生账号凭据处理完成；未建立HTTP登录会话。");
        } catch (Exception e) {
            System.err.println("隔离账号处理失败；连接、密码及摘要诊断已隐藏。");
            System.exit(1);
        }
    }
}
