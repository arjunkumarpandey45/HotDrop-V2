package com.arjun.hotdrop_backend.config;

import com.arjun.hotdrop_backend.dto.AdminUserDto;
import com.arjun.hotdrop_backend.dto.NotificationResponseDto;
import com.arjun.hotdrop_backend.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TimeConfigTest {

    private ObjectMapper buildConfiguredMapper() {
        TimeConfig config = new TimeConfig();
        Jackson2ObjectMapperBuilder builder = new Jackson2ObjectMapperBuilder();
        config.istLocalDateTimeJacksonCustomizer().customize(builder);
        return builder.build();
    }

    @Test
    @DisplayName("When real-world time is 8:50 PM IST (3:20 PM UTC), generated LocalDateTime is 8:50 PM, not 3:20 PM")
    void nowIstReturnsIstWallClockTimeWhenClockIsUtc() {
        Clock fixedUtcClock = Clock.fixed(Instant.parse("2026-12-31T15:20:00Z"), ZoneOffset.UTC);

        LocalDateTime storedValue = TimeConfig.nowIst(fixedUtcClock);

        assertThat(storedValue).isEqualTo(LocalDateTime.of(2026, 12, 31, 20, 50, 0));
        assertThat(storedValue.getHour()).isEqualTo(20);
        assertThat(storedValue.getMinute()).isEqualTo(50);
    }

    @Test
    @DisplayName("Configured ObjectMapper serializes LocalDateTime as ISO-8601 IST with +05:30 offset preserving precision")
    void serializesLocalDateTimeAsIstWithOffset() throws Exception {
        ObjectMapper mapper = buildConfiguredMapper();
        LocalDateTime timestamp = LocalDateTime.of(2026, 12, 31, 20, 50, 53, 634752000);

        AdminUserDto dto = AdminUserDto.builder()
                .id(UUID.randomUUID())
                .createdAt(timestamp)
                .updatedAt(LocalDateTime.of(2026, 12, 31, 20, 51, 0))
                .lastLoginAt(null)
                .build();

        String json = mapper.writeValueAsString(dto);

        assertThat(json).contains("\"createdAt\":\"2026-12-31T20:50:53.634752+05:30\"");
        assertThat(json).contains("\"updatedAt\":\"2026-12-31T20:51:00+05:30\"");
        assertThat(json).contains("\"lastLoginAt\":null");
    }

    @Test
    @DisplayName("Configured ObjectMapper deserializes Z, +05:30, bare ISO, and array timestamps into IST LocalDateTime")
    void deserializesVariousFormatsIntoIstLocalDateTime() throws Exception {
        ObjectMapper mapper = buildConfiguredMapper();

        assertThat(mapper.readValue("\"2026-12-31T15:20:53.634752Z\"", LocalDateTime.class))
                .isEqualTo(LocalDateTime.of(2026, 12, 31, 20, 50, 53, 634752000));
        assertThat(mapper.readValue("\"2026-12-31T20:50:53.634752+05:30\"", LocalDateTime.class))
                .isEqualTo(LocalDateTime.of(2026, 12, 31, 20, 50, 53, 634752000));
        assertThat(mapper.readValue("\"2026-12-31T20:50:53.634752\"", LocalDateTime.class))
                .isEqualTo(LocalDateTime.of(2026, 12, 31, 20, 50, 53, 634752000));
        assertThat(mapper.readValue("[2026,12,31,20,50,53,634752000]", LocalDateTime.class))
                .isEqualTo(LocalDateTime.of(2026, 12, 31, 20, 50, 53, 634752000));
    }

    @Test
    @DisplayName("NotificationResponseDto emits +05:30 IST offset even with a plain ObjectMapper (e.g. STOMP WebSocket)")
    void notificationDtoSerializesIstWithPlainObjectMapper() throws Exception {
        ObjectMapper plainMapper = new ObjectMapper().registerModule(new JavaTimeModule());
        NotificationResponseDto dto = NotificationResponseDto.builder()
                .id(UUID.randomUUID())
                .createdAt(LocalDateTime.of(2026, 12, 31, 20, 50, 41, 972183000))
                .build();

        String json = plainMapper.writeValueAsString(dto);

        assertThat(json).contains("\"createdAt\":\"2026-12-31T20:50:41.972183+05:30\"");
    }

    @Test
    @DisplayName("User prePersist and preUpdate generate IST wall-clock timestamps regardless of JVM timezone")
    void userLifecycleTimestampsUseIst() {
        User user = User.builder().build();
        LocalDateTime before = LocalDateTime.now(TimeConfig.IST_ZONE);
        user.prePersist();
        LocalDateTime after = LocalDateTime.now(TimeConfig.IST_ZONE);

        assertThat(user.getCreatedAt()).isBetween(before, after);
        assertThat(user.getUpdatedAt()).isEqualTo(user.getCreatedAt());

        LocalDateTime beforeUpdate = LocalDateTime.now(TimeConfig.IST_ZONE);
        user.preUpdate();
        LocalDateTime afterUpdate = LocalDateTime.now(TimeConfig.IST_ZONE);

        assertThat(user.getUpdatedAt()).isBetween(beforeUpdate, afterUpdate);
    }

    @Test
    @DisplayName("IstInstantConverter stores 3:20 PM UTC (8:50 PM IST) as 20:50 LocalDateTime and round-trips to exact Instant")
    void istInstantConverterRoundTripsWithoutShift() {
        TimeConfig.IstInstantConverter converter = new TimeConfig.IstInstantConverter();
        Instant instant = Instant.parse("2026-12-31T15:20:00Z");

        LocalDateTime dbWallClock = converter.convertToDatabaseColumn(instant);
        assertThat(dbWallClock).isEqualTo(LocalDateTime.of(2026, 12, 31, 20, 50, 0));
        assertThat(converter.convertToEntityAttribute(dbWallClock)).isEqualTo(instant);
        assertThat(converter.convertToDatabaseColumn(null)).isNull();
        assertThat(converter.convertToEntityAttribute(null)).isNull();
    }
}
