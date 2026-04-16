package pt.ulisboa.tecnico.cnv.raytracer;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.net.HttpURLConnection;
import java.net.URL;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.lang.management.OperatingSystemMXBean;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import pt.ulisboa.tecnico.cnv.javassist.tools.ICount;
import pt.ulisboa.tecnico.cnv.dynamodb.DynamoDBUtil;

public class RaytracerHandler implements HttpHandler, RequestHandler<Map<String, String>, String> {

    private final static ObjectMapper mapper = new ObjectMapper();

    @Override
    public void handle(HttpExchange he) throws IOException {
        
        
        
        ICount.resetCounters();
        
        Headers headers = he.getRequestHeaders();
        String requestId = headers.getFirst("Request-ID");
        String requestPath = he.getRequestURI().getPath();
        System.out.println("Request ID is received:" + requestId );
        he.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
        System.out.println("Depois do Adeus");
        if (he.getRequestMethod().equalsIgnoreCase("OPTIONS")) {
            he.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, OPTIONS");
            he.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type,Authorization");
            he.sendResponseHeaders(204, -1);
            return;
        }
        

        
        URI requestedUri = he.getRequestURI();
        
        String query = requestedUri.getRawQuery();
        
        Map<String, String> parameters = queryToMap(query);
       
        
        int scols = Integer.parseInt(parameters.get("scols"));
        int srows = Integer.parseInt(parameters.get("srows"));
        int wcols = Integer.parseInt(parameters.get("wcols"));
        int wrows = Integer.parseInt(parameters.get("wrows"));
        int coff = Integer.parseInt(parameters.get("coff"));
        int roff = Integer.parseInt(parameters.get("roff"));
        Main.ANTI_ALIAS = Boolean.parseBoolean(parameters.getOrDefault("aa", "false"));
        Main.MULTI_THREAD = Boolean.parseBoolean(parameters.getOrDefault("multi", "false"));
        
        InputStream stream = he.getRequestBody();
        Map<String, Object> body = mapper.readValue(stream, new TypeReference<>() {});
        

        byte[] input = ((String) body.get("scene")).getBytes();
        byte[] texmap = null;
        if (body.containsKey("texmap")) {
            
            ArrayList<Integer> texmapBytes = (ArrayList<Integer>) body.get("texmap");
            texmap = new byte[texmapBytes.size()];
            for (int i = 0; i < texmapBytes.size(); i++) {
                texmap[i] = texmapBytes.get(i).byteValue();
            }
        }
        
        
        
        byte[] result = handleRequest(input, texmap, scols, srows, wcols, wrows, coff, roff);
        
        String response = String.format("data:image/bmp;base64,%s", Base64.getEncoder().encodeToString(result));
        
        he.getResponseHeaders().set("Request-ID", requestId);
        
        
        

       
        
        String requestType = requestPath.substring(1);
        String currentInstanceId = getCurrentInstanceId();
        saveCountsToDynamoDB(currentInstanceId, requestType);

        he.sendResponseHeaders(200, response.length());
        OutputStream os = he.getResponseBody();
        os.write(response.getBytes());
        os.close();
    }

    public Map<String, String> queryToMap(String query) {
        if (query == null) {
            return null;
        }
        Map<String, String> result = new HashMap<>();
        for (String param : query.split("&")) {
            String[] entry = param.split("=");
            if (entry.length > 1) {
                result.put(entry[0], entry[1]);
            } else {
                result.put(entry[0], "");
            }
        }
        return result;
    }
    public static void printParameters(Map<String, String> parameters) {
        if (parameters == null || parameters.isEmpty()) {
            System.out.println("No parameters to print.");
            return;
        }

        for (Map.Entry<String, String> entry : parameters.entrySet()) {
            System.out.println(entry.getKey() + ": " + entry.getValue());
        }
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

    

    private byte[] handleRequest(byte[] input, byte[] texmap, int scols, int srows, int wcols, int wrows, int coff, int roff) {
        try {
            RayTracer rayTracer = new RayTracer(scols, srows, wcols, wrows, coff, roff);
            rayTracer.readScene(input, texmap);
            BufferedImage image = rayTracer.draw();
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(image, "bmp", baos);
            return baos.toByteArray();
        } catch (Exception e) {
            e.printStackTrace();
            return e.getMessage().getBytes();
        }
    }

    @Override
    public String handleRequest(Map<String, String> event, Context context) {
        Main.ANTI_ALIAS = Boolean.parseBoolean(event.getOrDefault("aa", "false"));
        Main.MULTI_THREAD = Boolean.parseBoolean(event.getOrDefault("multi", "false"));
        int scols = Integer.parseInt(event.get("scols"));
        int srows = Integer.parseInt(event.get("srows"));
        int wcols = Integer.parseInt(event.get("wcols"));
        int wrows = Integer.parseInt(event.get("wrows"));
        int coff = Integer.parseInt(event.get("coff"));
        int roff = Integer.parseInt(event.get("roff"));
        Base64.Decoder decoder = Base64.getDecoder();
        byte[] input = decoder.decode(event.get("input"));
        byte[] texmap = event.containsKey("texmap") ? decoder.decode(event.get("texmap")) : null;
        byte[] byteArrayResult = handleRequest(input, texmap, scols, srows, wcols, wrows, coff, roff);
        return Base64.getEncoder().encodeToString(byteArrayResult);
    }
}
