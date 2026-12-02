package cn.edu.club.event;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EventCreationInputTest {
    final ObjectMapper mapper = new ObjectMapper();
    ObjectNode valid() throws Exception { return (ObjectNode)mapper.readTree(EventCreationMvcTest.BODY); }
    @Test void unicodeTrimmingLimitsAndPlainTextPreservation() throws Exception {
        var body=valid().put("title","\u3000"+"😀".repeat(100)+"\u00a0").put("location","😀".repeat(200)).put("content","😀".repeat(5000));
        assertEquals(100,EventCreationInput.parse(body).title().codePointCount(0,200));
        assertEquals(10000,EventCreationInput.parse(body).content().length());
        for (String field : new String[]{"title","content","location"}) {
            var blank=valid().put(field,"\u3000\u00a0 "); assertThrows(EventInputFailure.class,()->EventCreationInput.parse(blank));
            var absent=valid(); absent.remove(field); assertThrows(EventInputFailure.class,()->EventCreationInput.parse(absent));
            int max=field.equals("title")?100:field.equals("location")?200:5000;
            var tooLong=valid().put(field,"😀".repeat(max+1)); assertThrows(EventInputFailure.class,()->EventCreationInput.parse(tooLong));
        }
        assertEquals(" <script>text</script> ",EventCreationInput.parse(valid().put("content"," <script>text</script> ")).content());
    }
    @Test void capacityRejectsCoercionAndOverflow() throws Exception {
        for (String value : new String[]{"0","-1","1.2","1.0","2147483648","\"2\"","null","true"}) {
            var body=valid(); body.set("capacity",mapper.readTree(value)); assertThrows(EventInputFailure.class,()->EventCreationInput.parse(body));
        }
        assertEquals(Integer.MAX_VALUE,EventCreationInput.parse(valid().put("capacity",Integer.MAX_VALUE)).capacity());
    }
    @Test void timestampsRequireOffsetNormalizeMillisAndFitMysql() throws Exception {
        assertEquals(Instant.parse("2030-01-02T00:00:00.123Z"),EventCreationInput.parse(valid().put("deadline","2030-01-02T08:00:00.123999999+08:00")).deadline());
        assertEquals(Instant.parse("2030-01-01T00:00:00.456Z"),EventCreationInput.parse(valid().put("registrationStartsAt","2030-01-01T08:00:00.456999999+08:00")).registrationStartsAt());
        assertNull(EventCreationInput.parse(valid()).registrationStartsAt());
        for (String value : new String[]{"not-a-date","2030-01-01T08:00:00","0999-01-01T00:00:00Z"})
            assertThrows(EventInputFailure.class,()->EventCreationInput.parse(valid().put("registrationStartsAt",value)));
        for (String value : new String[]{"2030-01-01T00:00:00","invalid","2030-02-30T00:00:00Z","0999-01-01T00:00:00Z","+10000-01-01T00:00:00Z","+999999999-12-31T23:59:59-18:00"}) {
            var body=valid().put("deadline",value); assertThrows(EventInputFailure.class,()->EventCreationInput.parse(body));
        }
    }
}
