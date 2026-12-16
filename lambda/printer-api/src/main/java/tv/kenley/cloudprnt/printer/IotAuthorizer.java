package tv.kenley.cloudprnt.printer;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import tv.kenley.cloudprnt.common.LogLine;
import tv.kenley.cloudprnt.common.Macs;
import tv.kenley.cloudprnt.common.Mqtt;
import tv.kenley.cloudprnt.common.Passwords;
import tv.kenley.cloudprnt.common.PrinterRecord;
import tv.kenley.cloudprnt.common.Printers;

/**
 * The AWS IoT Core custom authorizer for printers' MQTT connections. A printer signs in with its
 * CloudPRNT credentials: the user name is its MAC address (anything after a {@code ?} is IoT Core's
 * own), the password the one issued when it was registered. A printer may connect only as itself,
 * subscribe only to its own {@code to-device} topics and publish only to its own {@code to-server}
 * topics.
 */
final class IotAuthorizer {
  /** How long a connection may last before the printer must sign in again (the maximum). */
  static final int DISCONNECT_AFTER_SECONDS = 86_400;

  /** How often IoT Core asks again, so a deleted printer or new password takes effect. */
  static final int REFRESH_AFTER_SECONDS = 3_600;

  /**
   * The answer for anyone else. IoT Core rejects an answer without a principal ID and policies,
   * even one that denies.
   */
  static final Map<String, Object> DENIED =
      Map.of(
          "isAuthenticated",
          false,
          "principalId",
          "denied",
          "disconnectAfterInSeconds",
          DISCONNECT_AFTER_SECONDS,
          "refreshAfterInSeconds",
          REFRESH_AFTER_SECONDS,
          "policyDocuments",
          List.of());

  private final Printers printers;
  private final String arnPrefix;
  private final Consumer<String> log;

  /**
   * An authorizer for {@code printers}.
   *
   * @param arnPrefix {@code arn:<partition>:iot:<region>:<account>}
   */
  IotAuthorizer(Printers printers, String arnPrefix, Consumer<String> log) {
    this.printers = printers;
    this.arnPrefix = arnPrefix;
    this.log = log;
  }

  /** IoT Core's answer for the connection described by {@code event}. Never throws. */
  Map<String, Object> authorize(Map<String, Object> event) {
    Map<String, Object> mqtt = map(map(event.get("protocolData")).get("mqtt"));
    String username = string(mqtt.get("username"));
    String user = username == null ? "" : username.split("\\?", 2)[0];
    LogLine line = new LogLine().put("operation", "Authorize");
    Optional<PrinterRecord> printer =
        Macs.parse(user)
            .flatMap(printers::get)
            .filter(p ->
                password(mqtt).filter(pw -> Passwords.matches(pw, p.passwordHash())).isPresent());
    if (printer.isEmpty()) {
      log.accept(line.put("result", "denied").toJson());
      return DENIED;
    }
    String mac = printer.get().mac();
    log.accept(line.put("mac", mac).put("result", "allowed").toJson());
    return Map.of(
        "isAuthenticated",
        true,
        "principalId",
        Mqtt.id(mac),
        "disconnectAfterInSeconds",
        DISCONNECT_AFTER_SECONDS,
        "refreshAfterInSeconds",
        REFRESH_AFTER_SECONDS,
        "policyDocuments",
        List.of(policy(mac)));
  }

  /** The printer's IoT policy, as JSON. */
  String policy(String mac) {
    String id = Mqtt.id(mac);
    return "{\"Version\":\"2012-10-17\",\"Statement\":["
        + statement("iot:Connect", arnPrefix + ":client/" + id)
        + ","
        + statement("iot:Subscribe", arnPrefix + ":topicfilter/" + Mqtt.toDevice(mac) + "/#")
        + ","
        + statement("iot:Receive", arnPrefix + ":topic/" + Mqtt.toDevice(mac) + "/*")
        + ","
        + statement("iot:Publish", arnPrefix + ":topic/" + Mqtt.toServer(mac) + "/*")
        + "]}";
  }

  private static String statement(String action, String resource) {
    return "{\"Effect\":\"Allow\",\"Action\":\"" + action + "\",\"Resource\":\"" + resource + "\"}";
  }

  /** The password, which IoT Core passes base64-encoded. */
  private static Optional<String> password(Map<String, Object> mqtt) {
    String encoded = string(mqtt.get("password"));
    if (encoded == null) {
      return Optional.empty();
    }
    try {
      return Optional.of(new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> map(Object value) {
    return value instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
  }

  private static String string(Object value) {
    return value instanceof String s ? s : null;
  }
}
