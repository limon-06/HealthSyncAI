package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** One schedule card: a set of days that share a bedtime and/or wake-up time, with alarm switches. */
public class SleepSchedule implements Storable {
    public static final List<String> WEEK_CODES = List.of("MON", "TUE", "WED", "THU", "FRI", "SAT", "SUN");
    public static final List<String> WEEK_NAMES =
            List.of("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday");

    private final String id;
    private final String username;
    private final Set<String> days = new LinkedHashSet<>();   // codes from WEEK_CODES
    private final Integer bedMinutes;    // minutes since midnight, null = not set
    private final Integer wakeMinutes;
    private final boolean bedAlarm, wakeAlarm;

    public SleepSchedule(String username, Set<String> days, Integer bedMinutes, Integer wakeMinutes,
                         boolean bedAlarm, boolean wakeAlarm) {
        this(UUID.randomUUID().toString().substring(0, 8), username, days, bedMinutes, wakeMinutes, bedAlarm, wakeAlarm);
    }

    public SleepSchedule(String id, String username, Set<String> days, Integer bedMinutes, Integer wakeMinutes,
                         boolean bedAlarm, boolean wakeAlarm) {
        if (days == null || days.isEmpty()) throw new IllegalArgumentException("Pick at least one day.");
        for (String code : WEEK_CODES) if (days.contains(code)) this.days.add(code);   // keeps Monday..Sunday order
        if (this.days.isEmpty()) throw new IllegalArgumentException("Pick at least one day.");
        if (bedMinutes == null && wakeMinutes == null) throw new IllegalArgumentException("Set a bedtime or a wake-up time.");
        this.id = id;
        this.username = username;
        this.bedMinutes = valid(bedMinutes);
        this.wakeMinutes = valid(wakeMinutes);
        this.bedAlarm = bedAlarm && this.bedMinutes != null;
        this.wakeAlarm = wakeAlarm && this.wakeMinutes != null;
    }

    private static Integer valid(Integer minutes) {
        return minutes != null && minutes >= 0 && minutes <= 1439 ? minutes : null;
    }

    public static SleepSchedule fromFields(String[] f) {
        Set<String> d = new LinkedHashSet<>(Arrays.asList(f[2].split(",")));
        return new SleepSchedule(f[0], f[1], d, parse(f[3]), parse(f[4]),
                Boolean.parseBoolean(f[5]), Boolean.parseBoolean(f[6]));
    }

    private static Integer parse(String s) {
        return s == null || s.isBlank() || s.equals("-1") ? null : Integer.valueOf(s);
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public Set<String> getDays() { return days; }
    public Integer getBedMinutes() { return bedMinutes; }
    public Integer getWakeMinutes() { return wakeMinutes; }
    public boolean isBedAlarm() { return bedAlarm; }
    public boolean isWakeAlarm() { return wakeAlarm; }

    /** Readable title: "Every day", "Weekdays", "Weekends" or "Mon, Wed, Fri". */
    public String label() {
        if (days.size() == 7) return "Every day";
        if (days.equals(Set.of("MON", "TUE", "WED", "THU", "FRI"))) return "Weekdays";
        if (days.equals(Set.of("SAT", "SUN"))) return "Weekends";
        StringBuilder sb = new StringBuilder();
        for (String code : days) {
            if (sb.length() > 0) sb.append(", ");
            String full = WEEK_NAMES.get(WEEK_CODES.indexOf(code));
            sb.append(full, 0, 3);
        }
        return sb.toString();
    }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, username, String.join(",", days),
                bedMinutes == null ? "-1" : String.valueOf(bedMinutes),
                wakeMinutes == null ? "-1" : String.valueOf(wakeMinutes),
                String.valueOf(bedAlarm), String.valueOf(wakeAlarm)};
    }
}
