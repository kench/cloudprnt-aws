package tv.kenley.cloudprnt.jobs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.services.iotdataplane.IotDataPlaneClient;
import software.amazon.awssdk.services.iotdataplane.model.PublishRequest;
import software.amazon.awssdk.services.iotdataplane.model.PublishResponse;

final class IotTriggersTest {
  private final IotDataPlaneClient iot = mock(IotDataPlaneClient.class, CALLS_REAL_METHODS);
  private final List<String> errors = new ArrayList<>();
  private final IotTriggers triggers = new IotTriggers(iot, errors::add);

  @Test
  void publishesRequestPostToThePrintersTopic() {
    doReturn(PublishResponse.builder().build()).when(iot).publish(any(PublishRequest.class));

    triggers.requestPost("00:11:62:12:34:56");

    ArgumentCaptor<PublishRequest> request = ArgumentCaptor.forClass(PublishRequest.class);
    verify(iot).publish(request.capture());
    assertEquals("star/cloudprnt/to-device/001162123456/request-post", request.getValue().topic());
    assertEquals(1, request.getValue().qos());
    assertEquals("{\"title\":\"request-post\"}", request.getValue().payload().asUtf8String());
    assertTrue(errors.isEmpty());
  }

  @Test
  void failuresAreLoggedNotThrown() {
    doThrow(new IllegalStateException("down")).when(iot).publish(any(PublishRequest.class));

    triggers.requestPost("00:11:62:12:34:56");

    assertEquals(
        List.of("request-post to 00:11:62:12:34:56 failed: java.lang.IllegalStateException: down"),
        errors);
  }

  @Test
  void withoutBrokerNothingIsTriggered() {
    assertSame(Triggers.NONE, JobApiHandler.triggers(Optional.empty()));
    Triggers.NONE.requestPost("00:11:62:12:34:56");
  }
}
