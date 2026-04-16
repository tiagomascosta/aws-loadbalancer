package pt.ulisboa.tecnico.cnv.dynamodb;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import pt.ulisboa.tecnico.cnv.dynamodb.DynamoDBUtil;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.ScanRequest;
import software.amazon.awssdk.services.dynamodb.model.ScanResponse;
import software.amazon.awssdk.services.dynamodb.model.DynamoDbException;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Map;

public class DynamoDBHandler implements HttpHandler {

    private final DynamoDbClient dynamoDbClient;

    public DynamoDBHandler() {
        this.dynamoDbClient = DynamoDBUtil.getDynamoDbClient();
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String response;
        try {
            
            ScanRequest scanRequest = ScanRequest.builder()
                    .tableName("MetricsTable")
                    .build();
            ScanResponse scanResponse = dynamoDbClient.scan(scanRequest);

            
            StringBuilder responseBuilder = new StringBuilder();
            for (Map<String, AttributeValue> item : scanResponse.items()) {
                responseBuilder.append(item.toString()).append("\n");
            }
            response = responseBuilder.toString();

        } catch (DynamoDbException e) {
            response = "Failed to query DynamoDB: " + e.getMessage();
        }

        exchange.sendResponseHeaders(200, response.length());
        OutputStream os = exchange.getResponseBody();
        os.write(response.getBytes());
        os.close();
    }
}
