package com.healthsync.ai.model;

import com.healthsync.ai.storage.Storable;

import java.time.Duration;
import java.time.LocalTime;
import java.util.UUID;

/** One night of sleep. The duration is worked out from bed time and wake time (even across midnight). */
public class SleepEntry implements Storable {
    private final String id;
    private final String username;
    private final String date;            // the morning you woke up, yyyy-MM-dd
    private final String bedTime;         // HH:mm
    private final String wakeTime;        // HH:mm
    private final int quality;            // 1 (poor) to 5 (great)

    public SleepEntry(String username, String date, String bedTime, String wakeTime, int quality) {
        this(UUID.randomUUID().toString().substring(0, 8), username, date, bedTime, wakeTime, quality);
    }

    public SleepEntry(String id, String username, String date, String bedTime, String wakeTime, int quality) {
        if (quality < 1 || quality > 5) throw new IllegalArgumentException("Quality must be 1 to 5.");
        LocalTime.parse(bedTime);    // throws if the format is wrong
        LocalTime.parse(wakeTime);
        this.id = id;
        this.username = username;
        this.date = date;
        this.bedTime = bedTime;
        this.wakeTime = wakeTime;
        this.quality = quality;
    }

    public static SleepEntry fromFields(String[] f) {
        return new SleepEntry(f[0], f[1], f[2], f[3], f[4], Integer.parseInt(f[5]));
    }

    public String getId() { return id; }
    public String getUsername() { return username; }
    public String getDate() { return date; }
    public String getBedTime() { return bedTime; }
    public String getWakeTime() { return wakeTime; }
    public int getQuality() { return quality; }

    public double getDurationHours() {
        Duration d = Duration.between(LocalTime.parse(bedTime), LocalTime.parse(wakeTime));
        if (d.isNegative() || d.isZero()) d = d.plusHours(24);   // slept past midnight
        return d.toMinutes() / 60.0;
    }

    @Override public String getKey() { return id; }

    @Override
    public String[] toFields() {
        return new String[]{id, username, date, bedTime, wakeTime, String.valueOf(quality)};
    }
}
