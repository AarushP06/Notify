package com.notify.infrastructure;

import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/status")
public class StatusController {

    private final JdbcTemplate jdbcTemplate;

    public StatusController(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @GetMapping
    public ResponseEntity<StatusResponse> status() {
        boolean databaseAvailable;
        try {
            databaseAvailable = Integer.valueOf(1).equals(jdbcTemplate.queryForObject("SELECT 1", Integer.class));
        } catch (DataAccessException exception) {
            databaseAvailable = false;
        }

        return ResponseEntity.status(databaseAvailable ? 200 : 503)
                .cacheControl(CacheControl.noStore())
                .body(new StatusResponse("UP", databaseAvailable ? "UP" : "DOWN"));
    }

    public record StatusResponse(String application, String database) {
    }
}
