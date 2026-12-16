package tv.kenley.cloudprnt.jobs;

import java.util.function.Consumer;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.iotdataplane.IotDataPlaneClient;
import tv.kenley.cloudprnt.common.Mqtt;

/** Publishes CloudPRNT's {@code request-post} to the printer's topic on AWS IoT Core. */
final class IotTriggers implements Triggers {
  private final IotDataPlaneClient iot;
  private final Consumer<String> errorLog;

  IotTriggers(IotDataPlaneClient iot, Consumer<String> errorLog) {
    this.iot = iot;
    this.errorLog = errorLog;
  }

  @Override
  public void requestPost(String mac) {
    try {
      iot.publish(r ->
          r.topic(Mqtt.requestPostTopic(mac))
              .qos(1)
              .payload(SdkBytes.fromUtf8String(Mqtt.REQUEST_POST_PAYLOAD)));
    } catch (RuntimeException e) {
      errorLog.accept("request-post to " + mac + " failed: " + e);
    }
  }
}
