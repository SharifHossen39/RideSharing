package in.strikes.RideSharing.ride;

import in.strikes.RideSharing.ride.dto.RideSummaryResponse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class RideSummaryRepository {
    private final JdbcTemplate jdbc;

    public RideSummaryRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public RideSummaryResponse summarize() {
        return jdbc.queryForObject("""
                SELECT COUNT(*) AS total_rides,
                       COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed_rides,
                       COUNT(*) FILTER (WHERE status = 'CANCELLED') AS cancelled_rides,
                       COALESCE(SUM(estimated_fare) FILTER (WHERE status = 'COMPLETED'), 0.00) AS total_revenue
                FROM rides
                """, (row, number) -> new RideSummaryResponse(row.getLong("total_rides"),
                row.getLong("completed_rides"), row.getLong("cancelled_rides"), row.getBigDecimal("total_revenue")));
    }
}
