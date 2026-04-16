package pt.ulisboa.tecnico.cnv.imageproc;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.nio.file.Files;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Collectors;
import java.nio.file.Files;
import java.nio.file.Paths;

import javax.imageio.ImageIO;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import pt.ulisboa.tecnico.cnv.dynamodb.DynamoDBUtil;
import pt.ulisboa.tecnico.cnv.javassist.tools.ICount;

public abstract class ImageProcessingHandler implements HttpHandler, RequestHandler<Map<String,String>, String> {

    abstract BufferedImage process(BufferedImage bi) throws IOException;
    

    private String handleRequest(String inputEncoded, String format) {
        byte[] decoded = Base64.getDecoder().decode(inputEncoded);
        try {
            ByteArrayInputStream bais = new ByteArrayInputStream(decoded);
            BufferedImage bi = ImageIO.read(bais);
            bi = process(bi);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(bi, format, baos);
            return Base64.getEncoder().encodeToString(baos.toByteArray());
        } catch (IOException e) {
            return e.toString();
        }
    }

    @Override
    public void handle(HttpExchange t) throws IOException {
        
        Headers headers = t.getRequestHeaders();
        String requestPath = t.getRequestURI().getPath();
        
        String requestId = t.getRequestHeaders().getFirst("Request-ID");
        System.out.println("Resquest ID received is: " + requestId);
        t.getResponseHeaders().add("Access-Control-Allow-Origin", "*");

        if (t.getRequestMethod().equalsIgnoreCase("OPTIONS")) {
            t.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, OPTIONS");
            t.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type,Authorization");
            t.sendResponseHeaders(204, -1);
            return;
        }

        InputStream stream = t.getRequestBody();
        String result = new BufferedReader(new InputStreamReader(stream)).lines().collect(Collectors.joining("\n"));
        String[] resultSplits = result.split(",");
        String format = resultSplits[0].split("/")[1].split(";")[0];

        ICount.resetCounters();

        
        
        

        String output = handleRequest(resultSplits[1], format);
        
        
        output = String.format("data:image/%s;base64,%s", format, output);
        
        t.getResponseHeaders().set("Request-ID", requestId);

        

        String requestType = requestPath.substring(1);
        String currentInstanceId = getCurrentInstanceId();
        saveCountsToDynamoDB(currentInstanceId, requestType);

        t.sendResponseHeaders(200, output.length());
        OutputStream os = t.getResponseBody();
        os.write(output.getBytes());
        os.close();
    }

    @Override
    public String handleRequest(Map<String,String> event, Context context) {
        return handleRequest(event.get("body"), event.get("fileFormat"));
    }
    private static String getCurrentInstanceId() {
        String instanceId = null;
        try {
            instanceId = Files.readString(Paths.get("/var/lib/cloud/data/instance-id"));
        } catch (IOException e) {
            System.err.println("Failed to read instance ID from metadata: " + e.getMessage());
            e.printStackTrace(); // Print the stack trace for detailed error information
        }
        return instanceId;
    }

    private static void saveCountsToDynamoDB(String currentInstanceId, String requestType) {
        try {
            Map<Long, Long> basicBlockCounts = ICount.getNBlocks();
            Map<Long, Long> methodCounts = ICount.getNMethods();
            Map<Long, Long> instructionCount = ICount.getNInsts();

            DynamoDBUtil.saveCountsToDynamoDB(basicBlockCounts, methodCounts, instructionCount, currentInstanceId, requestType);
        } catch (Exception e) {
            System.err.println("Error saving counts to DynamoDB: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
