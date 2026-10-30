package cn.edu.club.system;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class DatabaseHealth {
    private final JdbcTemplate jdbc;

    public DatabaseHealth(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public boolean isAvailable() {
        try {
            return Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class));
        } catch (DataAccessException exception) {
            return false;
        }
    }
}
