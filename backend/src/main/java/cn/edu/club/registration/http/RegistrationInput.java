package cn.edu.club.registration.http;

import cn.edu.club.registration.domain.RegistrationFacts.*;
import cn.edu.club.registration.persistence.JdbcRegistrationRepository;
import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;

/** 此端点私有解析器，不改变其他模块的Jackson配置。 */
final class RegistrationInput {
    private static final ObjectMapper JSON = new ObjectMapper(JsonFactory.builder()
        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());
    private RegistrationInput() {}
    static final class Invalid extends RuntimeException {}
    static final class UnsupportedMedia extends RuntimeException {}
    static long eventId(String raw) {
        try {
            if (!raw.matches("[1-9][0-9]*")) throw new Invalid();
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) { throw new Invalid(); }
    }
    static Request request(byte[] bytes) {
        try (var parser = JSON.createParser(bytes)) {
            JsonNode body = JSON.readTree(parser);
            if (body == null || !body.isObject() || body.size() != 2 || parser.nextToken() != null
                    || !body.has("requestId") || !body.get("requestId").isTextual()
                    || !body.has("expectedState") || !body.get("expectedState").isTextual()
                    || !"ABSENT".equals(body.get("expectedState").textValue())) throw new Invalid();
            String id = body.get("requestId").textValue();
            JdbcRegistrationRepository.requestBytes(id);
            return new Request(id, Preconditions.absent());
        } catch (IOException | IllegalArgumentException ex) { throw new Invalid(); }
    }
}
