package tv.kenley.cloudprnt.common;

import java.util.Map;
import java.util.Optional;

/**
 * CloudPRNT Version MQTT in Trigger POST mode, on AWS IoT Core. Printers are named on the broker by
 * their MAC address in lower case without colons ({@code 001162123456}): IoT Core principals must
 * be alphanumeric, and the same form keeps client IDs and topics plain.
 *
 * @param host the IoT Core data endpoint, such as {@code abc123-ats.iot.us-west-2.amazonaws.com}
 * @param authorizer the name of the custom authorizer that checks printers' credentials
 */
public record Mqtt(String host, String authorizer) {
  /** The broker port: IoT Core takes username and password only on 443, with ALPN {@code mqtt}. */
  public static final int PORT = 443;

  /** The ALPN protocol IoT Core needs for custom authentication. */
  public static final String ALPN = "mqtt";

  /** The method that tells a printer to poll. */
  public static final String REQUEST_POST = "request-post";

  /** Its payload. */
  public static final String REQUEST_POST_PAYLOAD = "{\"title\":\"request-post\"}";

  private static final String TO_DEVICE = "star/cloudprnt/to-device/";
  private static final String TO_SERVER = "star/cloudprnt/to-server/";

  /**
   * The MQTT settings in {@code env} ({@code MQTT_HOST} and {@code MQTT_AUTHORIZER}), or empty if
   * {@code MQTT_HOST} isn't set.
   */
  public static Optional<Mqtt> from(Map<String, String> env) {
    String host = env.get("MQTT_HOST");
    if (host == null || host.isBlank()) {
      return Optional.empty();
    }
    return Optional.of(new Mqtt(host, env.get("MQTT_AUTHORIZER")));
  }

  /** {@code mac}, in the stored form, as the printer's name on the broker. */
  public static String id(String mac) {
    return mac.replace(":", "");
  }

  /** The prefix of the topics the printer subscribes to. */
  public static String toDevice(String mac) {
    return TO_DEVICE + id(mac);
  }

  /** The prefix of the topics the printer publishes to. */
  public static String toServer(String mac) {
    return TO_SERVER + id(mac);
  }

  /** The topic that tells the printer to poll. */
  public static String requestPostTopic(String mac) {
    return toDevice(mac) + "/" + REQUEST_POST;
  }
}
