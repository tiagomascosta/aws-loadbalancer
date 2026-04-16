package pt.ulisboa.tecnico.cnv.dynamodb;

import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.*;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

public class DynamoDBUtil {
    private static final DynamoDbClient dynamoDbClient = DynamoDbClient.builder()
            .region(Region.EU_NORTH_1)
            .credentialsProvider(DefaultCredentialsProvider.create())
            .build();

    private static final AtomicLong requestCounter = new AtomicLong(0);

    static {
        createTableIfNotExists();
    }

    public static DynamoDbClient getDynamoDbClient() {
        return dynamoDbClient;
    }

    private static void createTableIfNotExists() {
        try {
            DescribeTableRequest describeTableRequest = DescribeTableRequest.builder()
                    .tableName("MetricsTable")
                    .build();
            dynamoDbClient.describeTable(describeTableRequest);
            System.out.println("Table already exists.");
        } catch (ResourceNotFoundException e) {
            System.out.println("Table not found. Creating table...");
            CreateTableRequest request = CreateTableRequest.builder()
                    .attributeDefinitions(
                            AttributeDefinition.builder().attributeName("RequestId").attributeType(ScalarAttributeType.N).build()
                            
                    )
                    .keySchema(
                            KeySchemaElement.builder().attributeName("RequestId").keyType(KeyType.HASH).build()
                    )
                    .provisionedThroughput(
                            ProvisionedThroughput.builder().readCapacityUnits(100L).writeCapacityUnits(100L).build()
                    )
                    .tableName("MetricsTable")
                    .build();
            dynamoDbClient.createTable(request);
            System.out.println("Table created successfully.");
        } catch (DynamoDbException e) {
            System.err.println("Error creating table: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public static void saveCountsToDynamoDB(Map<Long, Long> basicBlockCounts, Map<Long, Long> methodCounts, Map<Long, Long> instructionCounts, String currentInstanceId, String requestType) {
        long requestId = requestCounter.incrementAndGet();
        try {
            System.out.println("Saving counts to DynamoDB...");

            for (Map.Entry<Long, Long> entry : basicBlockCounts.entrySet()) {
                long threadId = entry.getKey();
                long basicBlockCount = entry.getValue();
                long methodCount = methodCounts.getOrDefault(threadId, 0L);
                long instructionCount = instructionCounts.getOrDefault(threadId, 0L);

                saveAllCountsToDynamoDB(requestId,threadId, basicBlockCount, methodCount, instructionCount, currentInstanceId, requestType);
            }

            System.out.println("Counts saved successfully.");
        } catch (Exception e) {
            System.err.println("Error saving counts to DynamoDB: " + e.getMessage());
            e.printStackTrace();
            cleanupMemory();
        }
    }

    public static void saveAllCountsToDynamoDB(long requestId,long threadId, long basicBlockCount, long methodCount, long instructionCount, String currentInstanceId, String requestType) {
        try {
            Map<String, AttributeValue> item = new HashMap<>();
            item.put("RequestId", AttributeValue.builder().n(String.valueOf(requestId)).build());
            item.put("ThreadId", AttributeValue.builder().n(String.valueOf(threadId)).build());
            item.put("BasicBlockCount", AttributeValue.builder().n(String.valueOf(basicBlockCount)).build());
            item.put("MethodCount", AttributeValue.builder().n(String.valueOf(methodCount)).build());
            item.put("InstructionCount", AttributeValue.builder().n(String.valueOf(instructionCount)).build());
            item.put("InstanceId", AttributeValue.builder().s(currentInstanceId).build());
            item.put("RequestType", AttributeValue.builder().s(requestType).build());

            PutItemRequest request = PutItemRequest.builder()
                    .tableName("MetricsTable")
                    .item(item)
                    .build();

            dynamoDbClient.putItem(request);
        } catch (DynamoDbException e) {
            System.err.println("Error saving counts to DynamoDB: " + e.getMessage());
            e.printStackTrace();
            cleanupMemory();
        }
    }

    public static void printAllItems() {
        try {
            ScanRequest scanRequest = ScanRequest.builder()
                    .tableName("MetricsTable")
                    .build();

            ScanResponse response = dynamoDbClient.scan(scanRequest);
            for (Map<String, AttributeValue> item : response.items()) {
                System.out.println("Item: " + item);
            }
        } catch (DynamoDbException e) {
            System.err.println("Error scanning items: " + e.getMessage());
            e.printStackTrace();
            cleanupMemory();
        }
    }
    

    private static void cleanupMemory() {
        
        System.gc();

        System.out.println("Memory cleanup performed.");
    }

    public static void main(String[] args) {
        
        printAllItems();
    }
}
