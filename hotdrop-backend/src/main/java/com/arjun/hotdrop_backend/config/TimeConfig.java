package com.arjun.hotdrop_backend.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonDeserializer;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.SerializerProvider;
import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * Standardizes {@code timestamp without time zone} generation and wire serialization on IST ({@code Asia/Kolkata}).
 * Applies to Spring's HTTP {@code ObjectMapper} without modifying Redis cache serialization in {@link RedisConfig}.
 * {@code timestamptz} columns remain instant-based via {@link java.time.Instant}.
 */
@Configuration
public class TimeConfig {

    public static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");

    public static LocalDateTime nowIst() {
        return LocalDateTime.now(IST_ZONE);
    }

    public static LocalDateTime nowIst(Clock clock) {
        return LocalDateTime.now(clock.withZone(IST_ZONE));
    }

    @Bean
    public Jackson2ObjectMapperBuilderCustomizer istLocalDateTimeJacksonCustomizer() {
        return builder -> builder
                .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .serializerByType(LocalDateTime.class, new IstLocalDateTimeSerializer())
                .deserializerByType(LocalDateTime.class, new IstLocalDateTimeDeserializer());
    }

    /**
     * Maps {@link Instant} fields backed by PostgreSQL {@code timestamp without time zone} columns
     * to IST ({@code Asia/Kolkata}) wall-clock values without depending on JVM or DB session timezones.
     */
    @Converter
    public static class IstInstantConverter implements AttributeConverter<Instant, LocalDateTime> {
        @Override
        public LocalDateTime convertToDatabaseColumn(Instant attribute) {
            return attribute == null ? null : LocalDateTime.ofInstant(attribute, IST_ZONE);
        }

        @Override
        public Instant convertToEntityAttribute(LocalDateTime dbData) {
            return dbData == null ? null : dbData.atZone(IST_ZONE).toInstant();
        }
    }

    public static final class IstLocalDateTimeSerializer extends JsonSerializer<LocalDateTime> {
        @Override
        public void serialize(LocalDateTime value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
            if (value == null) {
                gen.writeNull();
                return;
            }
            gen.writeString(value.atZone(IST_ZONE).toOffsetDateTime().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME));
        }
    }

    public static final class IstLocalDateTimeDeserializer extends JsonDeserializer<LocalDateTime> {
        @Override
        public LocalDateTime deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
            JsonToken token = p.currentToken();
            if (token == JsonToken.VALUE_NULL) {
                return null;
            }
            if (token == JsonToken.START_ARRAY) {
                int[] parts = new int[7];
                int count = 0;
                while (p.nextToken() != JsonToken.END_ARRAY) {
                    if (count < parts.length) {
                        parts[count] = p.getIntValue();
                    }
                    count++;
                }
                if (count < 3) {
                    return (LocalDateTime) ctxt.handleUnexpectedToken(LocalDateTime.class, p);
                }
                return LocalDateTime.of(
                        parts[0],
                        parts[1],
                        parts[2],
                        count > 3 ? parts[3] : 0,
                        count > 4 ? parts[4] : 0,
                        count > 5 ? parts[5] : 0,
                        count > 6 ? parts[6] : 0
                );
            }
            String text = p.getText();
            if (text == null) {
                return null;
            }
            String trimmed = text.trim();
            if (trimmed.isEmpty()) {
                return null;
            }
            try {
                return OffsetDateTime.parse(trimmed, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
                        .atZoneSameInstant(IST_ZONE)
                        .toLocalDateTime();
            } catch (DateTimeParseException ignored) {
                // Fall back to bare ISO local date-time (already IST by backend storage convention).
            }
            String normalized = (trimmed.length() > 10 && trimmed.charAt(10) == ' ')
                    ? trimmed.substring(0, 10) + "T" + trimmed.substring(11)
                    : trimmed;
            return LocalDateTime.parse(normalized, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
    }
}
