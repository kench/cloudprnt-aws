package tv.kenley.cloudprnt.printer;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import java.util.Map;
import tv.kenley.cloudprnt.common.DynamoPrinters;
import tv.kenley.cloudprnt.common.Settings;

/**
 * The Lambda entry point for the IoT Core custom authorizer. Its handler string is {@code
 * tv.kenley.cloudprnt.printer.IotAuthorizerHandler::handleRequest}. It needs {@code PRINTERS_TABLE}
 * and {@code IOT_ARN_PREFIX}.
 */
public final class IotAuthorizerHandler
    implements RequestHandler<Map<String, Object>, Map<String, Object>> {
  private final IotAuthorizer authorizer;

  /** The handler Lambda creates once per execution environment, configured from the environment. */
  public IotAuthorizerHandler() {
    this(fromEnvironment(System.getenv()));
  }

  IotAuthorizerHandler(IotAuthorizer authorizer) {
    this.authorizer = authorizer;
  }

  @Override
  public Map<String, Object> handleRequest(Map<String, Object> event, Context context) {
    return authorizer.authorize(event);
  }

  static IotAuthorizer fromEnvironment(Map<String, String> env) {
    String table = env.get("PRINTERS_TABLE");
    String arnPrefix = env.get("IOT_ARN_PREFIX");
    if (table == null || table.isBlank() || arnPrefix == null || arnPrefix.isBlank()) {
      throw new IllegalArgumentException("PRINTERS_TABLE and IOT_ARN_PREFIX must be set");
    }
    return new IotAuthorizer(
        new DynamoPrinters(Settings.dynamoDb(), table), arnPrefix, System.out::println);
  }
}
