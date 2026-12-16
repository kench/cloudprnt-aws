/**
 * @fileoverview CloudPRNT Version MQTT (Trigger POST) on AWS IoT Core: the
 * custom authorizer that lets printers sign in with their CloudPRNT
 * credentials, and the account's IoT data endpoint.
 */

import {Aws, Duration} from 'aws-cdk-lib';
import type {ITable} from 'aws-cdk-lib/aws-dynamodb';
import {PolicyStatement, ServicePrincipal} from 'aws-cdk-lib/aws-iam';
import {CfnAuthorizer} from 'aws-cdk-lib/aws-iot';
import {Architecture, Function, Runtime} from 'aws-cdk-lib/aws-lambda';
import type {Code} from 'aws-cdk-lib/aws-lambda';
import {LogGroup, RetentionDays} from 'aws-cdk-lib/aws-logs';
import {
  AwsCustomResource,
  AwsCustomResourcePolicy,
  PhysicalResourceId,
} from 'aws-cdk-lib/custom-resources';
import {Construct} from 'constructs';

/** The authorizer's Lambda handler, in the printer endpoint's package. */
export const IOT_AUTHORIZER_HANDLER =
  'tv.kenley.cloudprnt.printer.IotAuthorizerHandler::handleRequest';

/** The authorizer's name, which printers give in their MQTT user name. */
export const IOT_AUTHORIZER_NAME = 'CloudPrnt';

/** The topics the job API may publish to: each printer's `request-post`. */
export const REQUEST_POST_TOPICS =
  'topic/star/cloudprnt/to-device/*/request-post';

/** `arn:<partition>:iot:<region>:<account>`, the start of every IoT ARN. */
export const IOT_ARN_PREFIX = `arn:${Aws.PARTITION}:iot:${Aws.REGION}:${Aws.ACCOUNT_ID}`;

/** Settings for {@link Mqtt}. */
export interface MqttProps {
  /** The printers table, whose passwords the authorizer checks. */
  readonly printers: ITable;
  /** The printer endpoint's deployment package, which has the authorizer. */
  readonly code: Code;
}

/** The IoT Core custom authorizer and the data endpoint printers connect to. */
export class Mqtt extends Construct {
  /** Checks printers' MQTT credentials. */
  readonly authorizerFunction: Function;

  /** The custom authorizer. */
  readonly authorizer: CfnAuthorizer;

  /** The account's IoT Core data endpoint (ATS), such as `abc123-ats.iot.us-west-2.amazonaws.com`. */
  readonly host: string;

  constructor(scope: Construct, id: string, props: MqttProps) {
    super(scope, id);

    this.authorizerFunction = new Function(this, 'Authorizer', {
      description: 'IoT Core custom authorizer for CloudPRNT printers',
      runtime: Runtime.JAVA_25,
      architecture: Architecture.ARM_64,
      handler: IOT_AUTHORIZER_HANDLER,
      code: props.code,
      memorySize: 1024,
      // IoT Core waits at most 5 seconds for an authorizer.
      timeout: Duration.seconds(5),
      logGroup: new LogGroup(this, 'AuthorizerLogs', {
        retention: RetentionDays.ONE_MONTH,
      }),
      environment: {
        PRINTERS_TABLE: props.printers.tableName,
        IOT_ARN_PREFIX,
        JAVA_TOOL_OPTIONS: '-XX:+TieredCompilation -XX:TieredStopAtLevel=1',
      },
    });
    // It only reads printers' password hashes.
    this.authorizerFunction.addToRolePolicy(
      new PolicyStatement({
        actions: ['dynamodb:GetItem'],
        resources: [props.printers.tableArn],
      }),
    );

    // Printers send a user name and password, not a signed token.
    this.authorizer = new CfnAuthorizer(this, 'IotAuthorizer', {
      authorizerName: IOT_AUTHORIZER_NAME,
      authorizerFunctionArn: this.authorizerFunction.functionArn,
      signingDisabled: true,
      status: 'ACTIVE',
    });
    this.authorizerFunction.addPermission('IotInvoke', {
      principal: new ServicePrincipal('iot.amazonaws.com'),
      sourceArn: this.authorizer.attrArn,
    });

    // The data endpoint's host differs by account, and only the API knows it.
    const endpoint = new AwsCustomResource(this, 'Endpoint', {
      onUpdate: {
        service: 'Iot',
        action: 'describeEndpoint',
        parameters: {endpointType: 'iot:Data-ATS'},
        physicalResourceId: PhysicalResourceId.of('iot-data-ats-endpoint'),
      },
      // DescribeEndpoint has no resource-level permissions.
      policy: AwsCustomResourcePolicy.fromSdkCalls({
        resources: AwsCustomResourcePolicy.ANY_RESOURCE,
      }),
      installLatestAwsSdk: false,
    });
    this.host = endpoint.getResponseField('endpointAddress');
  }
}
