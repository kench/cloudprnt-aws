package tv.kenley.cloudprnt.printer;

import java.util.List;
import java.util.Optional;
import tv.kenley.cloudprnt.common.Mqtt;
import tv.kenley.cloudprnt.protocol.model.GetServerSettingOutput;
import tv.kenley.cloudprnt.protocol.model.MqttAuthenticationSetting;
import tv.kenley.cloudprnt.protocol.model.MqttConnectionSetting;
import tv.kenley.cloudprnt.protocol.model.MqttTlsSetting;
import tv.kenley.cloudprnt.protocol.model.NoServerSetting;
import tv.kenley.cloudprnt.protocol.model.SettingForMqtt;

/**
 * The settings a printer asks for at start-up. With a broker, they put the printer in Trigger POST
 * mode on AWS IoT Core: it signs in with its CloudPRNT credentials, which the custom authorizer
 * checks, and polls when told to. Without one, they are a 404, and the printer keeps to HTTP.
 */
final class ServerSettings {
  /** How often a printer polls anyway, in case it missed a trigger. */
  static final int POLLING_TIME_SEC = 60;

  private final Optional<Mqtt> mqtt;

  ServerSettings(Optional<Mqtt> mqtt) {
    this.mqtt = mqtt;
  }

  /** The settings for the printer with {@code mac}, in the stored form. */
  GetServerSettingOutput forPrinter(String mac) {
    Mqtt broker =
        mqtt.orElseThrow(
            () -> NoServerSetting.builder().message("This server has no MQTT broker.").build());
    String id = Mqtt.id(mac);
    // IoT Core finds the authorizer by the name in the user name's query string. The authorizer
    // reads the MAC address before the "?".
    String username =
        broker.authorizer() == null
            ? id
            : id + "?x-amz-customauthorizer-name=" + broker.authorizer();
    return GetServerSettingOutput.builder()
        .title("star_cloudprnt_server_setting")
        .version("1.0.0")
        .serverSupportProtocol(List.of("HTTP", "MQTT"))
        .settingForMQTT(
            SettingForMqtt.builder()
                .useTriggerPOST(true)
                .pollingTimeSec(POLLING_TIME_SEC)
                .mqttConnectionSetting(
                    MqttConnectionSetting.builder()
                        .hostName(broker.host())
                        .portNumber(Mqtt.PORT)
                        .useTls(true)
                        .deviceSubscribeTopicName(Mqtt.toDevice(mac))
                        .devicePublishTopicName(Mqtt.toServer(mac))
                        .authenticationSetting(
                            MqttAuthenticationSetting.builder()
                                .clientId(id)
                                .username(username)
                                // The printer fills in its CloudPRNT password.
                                .password("{PASSWORD}")
                                .build())
                        .tlsSetting(MqttTlsSetting.builder().alpn(List.of(Mqtt.ALPN)).build())
                        .build())
                .build())
        .build();
  }
}
