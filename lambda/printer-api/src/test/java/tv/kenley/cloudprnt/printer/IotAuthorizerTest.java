package tv.kenley.cloudprnt.printer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tv.kenley.cloudprnt.common.InMemoryPrinters;
import tv.kenley.cloudprnt.common.Passwords;
import tv.kenley.cloudprnt.common.PrinterRecord;

final class IotAuthorizerTest {
  private static final String MAC = "00:11:62:12:34:56";
  private static final String PASSWORD = "secret-password";
  private static final String ARN = "arn:aws:iot:us-west-2:123456789012";

  private final InMemoryPrinters printers = new InMemoryPrinters();
  private final List<String> log = new ArrayList<>();
  private final IotAuthorizerHandler handler =
      new IotAuthorizerHandler(new IotAuthorizer(printers, ARN, log::add));

  @BeforeEach
  void register() {
    printers.create(
        PrinterRecord.registered(
            MAC, "Front", Passwords.hash(PASSWORD), Instant.parse("2026-11-25T09:00:00Z")));
  }

  private static Map<String, Object> event(String username, String password) {
    Map<String, Object> mqtt = new HashMap<>();
    mqtt.put("clientId", "001162123456");
    if (username != null) {
      mqtt.put("username", username);
    }
    if (password != null) {
      mqtt.put("password", password);
    }
    return Map.of("protocols", List.of("tls", "mqtt"), "protocolData", Map.of("mqtt", mqtt));
  }

  private static String b64(String text) {
    return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }

  @Test
  void printersMayUseOnlyTheirOwnClientIdAndTopics() {
    Map<String, Object> answer =
        handler.handleRequest(
            event("001162123456?x-amz-customauthorizer-name=CloudPrnt", b64(PASSWORD)), null);

    assertEquals(true, answer.get("isAuthenticated"));
    assertEquals("001162123456", answer.get("principalId"));
    assertEquals(86_400, answer.get("disconnectAfterInSeconds"));
    assertEquals(3_600, answer.get("refreshAfterInSeconds"));
    assertEquals(
        List.of(
            "{\"Version\":\"2012-10-17\",\"Statement\":["
                + "{\"Effect\":\"Allow\",\"Action\":\"iot:Connect\",\"Resource\":\""
                + ARN
                + ":client/001162123456\"},"
                + "{\"Effect\":\"Allow\",\"Action\":\"iot:Subscribe\",\"Resource\":\""
                + ARN
                + ":topicfilter/star/cloudprnt/to-device/001162123456/#\"},"
                + "{\"Effect\":\"Allow\",\"Action\":\"iot:Receive\",\"Resource\":\""
                + ARN
                + ":topic/star/cloudprnt/to-device/001162123456/*\"},"
                + "{\"Effect\":\"Allow\",\"Action\":\"iot:Publish\",\"Resource\":\""
                + ARN
                + ":topic/star/cloudprnt/to-server/001162123456/*\"}]}"),
        answer.get("policyDocuments"));
    assertEquals(
        List.of(
            "{\"operation\":\"Authorize\",\"mac\":\"00:11:62:12:34:56\",\"result\":\"allowed\"}"),
        log);
  }

  @Test
  void theUserNameMayHaveColons() {
    assertEquals(
        true, handler.handleRequest(event(MAC, b64(PASSWORD)), null).get("isAuthenticated"));
  }

  @Test
  void wrongOrMissingCredentialsAreDenied() {
    Map<String, Object> denied =
        Map.of(
            "isAuthenticated",
            false,
            "principalId",
            "denied",
            "disconnectAfterInSeconds",
            86_400,
            "refreshAfterInSeconds",
            3_600,
            "policyDocuments",
            List.of());
    assertEquals(denied, handler.handleRequest(event("001162123456", b64("wrong")), null));
    assertEquals(denied, handler.handleRequest(event("001162000000", b64(PASSWORD)), null));
    assertEquals(denied, handler.handleRequest(event("nope", b64(PASSWORD)), null));
    assertEquals(denied, handler.handleRequest(event("001162123456", "!!!"), null));
    assertEquals(denied, handler.handleRequest(event("001162123456", null), null));
    assertEquals(denied, handler.handleRequest(event(null, b64(PASSWORD)), null));
    assertEquals(denied, handler.handleRequest(Map.of(), null));
    assertEquals("{\"operation\":\"Authorize\",\"result\":\"denied\"}", log.getLast());
  }

  @Test
  void needsItsSettings() {
    assertThrows(IllegalArgumentException.class, IotAuthorizerHandler::new);
    assertThrows(
        IllegalArgumentException.class,
        () -> IotAuthorizerHandler.fromEnvironment(Map.of("PRINTERS_TABLE", "t")));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            IotAuthorizerHandler.fromEnvironment(
                Map.of("PRINTERS_TABLE", " ", "IOT_ARN_PREFIX", "a")));
  }
}
