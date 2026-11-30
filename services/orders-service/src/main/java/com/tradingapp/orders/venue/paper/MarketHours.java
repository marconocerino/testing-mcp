package com.tradingapp.orders.venue.paper;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.springframework.stereotype.Component;

/**
 * Regular US market hours: Monday to Friday, 09:30 to 16:00 New York time. Holidays and early
 * closes are not modelled (mock).
 */
@Component
public class MarketHours {

    static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
    static final LocalTime OPEN = LocalTime.of(9, 30);
    static final LocalTime CLOSE = LocalTime.of(16, 0);

    public boolean isOpen(Instant at) {
        ZonedDateTime t = at.atZone(NEW_YORK);
        if (t.getDayOfWeek() == DayOfWeek.SATURDAY || t.getDayOfWeek() == DayOfWeek.SUNDAY) return false;
        LocalTime time = t.toLocalTime();
        return !time.isBefore(OPEN) && time.isBefore(CLOSE);
    }
}
