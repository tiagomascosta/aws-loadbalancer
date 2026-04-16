package pt.ulisboa.tecnico.cnv.loadbalancer;

import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;
import software.amazon.awssdk.services.lambda.model.InvokeResponse;
import software.amazon.awssdk.services.lambda.model.LambdaException;
import software.amazon.awssdk.core.SdkBytes;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import pt.ulisboa.tecnico.cnv.loadbalancer.LoadBalancer.AddInstanceHandler;
import pt.ulisboa.tecnico.cnv.loadbalancer.LoadBalancer.LoadHandler;

import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.services.ec2.model.TerminateInstancesRequest;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.cloudwatch.model.*;
import software.amazon.awssdk.services.cloudwatch.CloudWatchClient;
import software.amazon.awssdk.services.cloudwatch.model.GetMetricStatisticsRequest;
import software.amazon.awssdk.services.cloudwatch.model.GetMetricStatisticsResponse;
import software.amazon.awssdk.services.cloudwatch.model.Datapoint;
import software.amazon.awssdk.services.cloudwatch.model.Dimension;
import software.amazon.awssdk.services.cloudwatch.model.Statistic;
import software.amazon.awssdk.services.ec2.Ec2Client;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesRequest;
import software.amazon.awssdk.services.ec2.model.DescribeInstancesResponse;
import software.amazon.awssdk.services.ec2.model.Instance;
import software.amazon.awssdk.services.ec2.model.Reservation;
import software.amazon.awssdk.services.ec2.model.RunInstancesRequest;
import software.amazon.awssdk.services.ec2.model.RunInstancesResponse;

import org.slf4j.LoggerFactory;
import java.util.concurrent.TimeUnit;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class LoadBalancer {

    /** Resolves credentials from the environment, ~/.aws/credentials, or container role (same as AWS CLI). */
    private static final AwsCredentialsProvider AWS_CREDENTIALS = DefaultCredentialsProvider.create();

    private static final int PORT = 8080;
    private static String[] VM_WORKERS = {};
    private static Map<String, String> ipToInstanceIdMap = new HashMap<>();
    private static final Stack<RequestInfo> pendingRequests = new Stack<>();
    public static Double currentGroupCPUUtilization = 0.0;

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(PORT), 0);
        server.createContext("/test", new TestHandler());
        server.createContext("/blurimage", new LoadHandler());
        server.createContext("/enhanceimage", new LoadHandler());
        server.createContext("/raytracer", new LoadHandler());
        server.createContext("/addinstance", new AddInstanceHandler());
        server.createContext("/removeinstance", new RemoveInstanceHandler());
        
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        System.out.println("Server started on port " + PORT);
        
        ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(1);
        scheduler.scheduleAtFixedRate(() -> getCpuUsageFromCloudWatch(), 0, 30, TimeUnit.SECONDS);
    }

    public static void getCpuUsageFromCloudWatch() {
        double totalUtilization = 0.0;
        int numberOfInstances = 0;

        
        for (Map.Entry<String, String> entry : ipToInstanceIdMap.entrySet()) {
            String ipAddress = entry.getKey();
            String instanceId = entry.getValue();

            
            double cpuUtilization = getCPUUtilizationForInstance(instanceId);

            
            if (cpuUtilization >= 0) {
                totalUtilization += cpuUtilization;
                numberOfInstances++;
            }
        }

    
        
        double meanCPUUtilization = (numberOfInstances > 0) ? totalUtilization / numberOfInstances : 0.0;
        currentGroupCPUUtilization = meanCPUUtilization;
        
       
    }

    public static double getCPUUtilizationForInstance(String instanceId) {
        try {
            CloudWatchClient cloudWatch = CloudWatchClient.builder()
                    .credentialsProvider(AWS_CREDENTIALS)
                    .region(Region.EU_NORTH_1)
                    .build();
    
            double totalCpuUtilization = 0.0;
            GetMetricStatisticsRequest requestCW = GetMetricStatisticsRequest.builder()
                    .namespace("AWS/EC2")
                    .metricName("CPUUtilization")
                    .dimensions(Dimension.builder()
                            .name("InstanceId")
                            .value(instanceId)
                            .build())
                    .startTime(Instant.now().minusSeconds(60))
                    .endTime(Instant.now())
                    .period(60)
                    .statistics(Statistic.AVERAGE)
                    .build();
    
            GetMetricStatisticsResponse response = cloudWatch.getMetricStatistics(requestCW);
            List<Datapoint> dataPoints = response.datapoints();
            int count = 0;
    
            for (Datapoint datapoint : dataPoints) {
                Double cpuUtilization = datapoint.average();
                if (cpuUtilization != null) {
                    totalCpuUtilization += cpuUtilization;
                    count++;
                }
            }
    
            // Calculate the mean CPU utilization
            return count > 0 ? totalCpuUtilization / count : 0.0;
        } catch (CloudWatchException e) {
            System.err.println("Error fetching CPU utilization for instance " + instanceId + ": " + e.getMessage());
            return -1; // Indicate error with a negative value
        }
    }

    static class TestHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("GET".equals(exchange.getRequestMethod())) {
                String response = "Load Balancer is active";
                LoadBalancer.sendResponse(exchange, 200, response);
            } else {
                LoadBalancer.sendResponse(exchange, 405, "");
            }
        }
    }
    
    static class RemoveInstanceHandler implements HttpHandler {
        @Override
         public void handle(HttpExchange exchange) throws IOException {
             if ("POST".equals(exchange.getRequestMethod())) {
                 
                String response = "This was the query: <" + exchange.getRequestURI().getQuery() + ">";
                String hostname = exchange.getRequestURI().getQuery();
                String[] parts1 = hostname.split("&");
                
                String dnsName = parts1[0];
                String instanceID = parts1[1];

                String[] parts = dnsName.split("\\.");
            
            
                String ipAddress = parts[0].replace("ec2-", "").replace("-", ".").split("\\.compute")[0];
                String Address = "http://" + ipAddress + ":" + "8000";
                 
                String valueToRemove = Address;
                int indexToRemove = -1;
                for (int i = 0; i < VM_WORKERS.length; i++) {
                    if (VM_WORKERS[i].equals(valueToRemove)) {
                        indexToRemove = i;
                        break;
                    }
                }
                if (indexToRemove != -1) {
                    String[] newArray = new String[VM_WORKERS.length - 1];
                    System.arraycopy(VM_WORKERS, 0, newArray, 0, indexToRemove);
                    System.arraycopy(VM_WORKERS, indexToRemove + 1, newArray, indexToRemove, VM_WORKERS.length - indexToRemove - 1);
                    VM_WORKERS = newArray;
                }
                for (int i = 0; i < VM_WORKERS.length; i++) {
                    System.out.println("After removing the VM_worker, the list is like this:" + VM_WORKERS[i]);
                }

                ipToInstanceIdMap.remove(Address);
 
                System.out.println("The VM worker with the DNS: " + Address + " was removed from the active VM Workers List.");
                exchange.sendResponseHeaders(200, response.length());
                OutputStream os = exchange.getResponseBody();
                os.write(response.getBytes());
                os.close();
             } else {
                 LoadBalancer.sendResponse(exchange, 405, "");
             }
         }
     }
     
     static class AddInstanceHandler implements HttpHandler {
        @Override
         public void handle(HttpExchange exchange) throws IOException {
             if ("POST".equals(exchange.getRequestMethod())) {
                
                String response = "This was the query: <" + exchange.getRequestURI().getQuery() + ">";
                String hostname = exchange.getRequestURI().getQuery();
                String[] parts1 = hostname.split("&");
                String dnsName = parts1[0];
                String instanceID = parts1[1];
                String[] parts = dnsName.split("\\.");
                
            
                String ipAddress = parts[0].replace("ec2-", "").replace("-", ".").split("\\.compute")[0];
                String Address = "http://" + ipAddress + ":" + "8000";
                VM_WORKERS = Arrays.copyOf(VM_WORKERS, VM_WORKERS.length + 1);
                VM_WORKERS[VM_WORKERS.length - 1] = Address;

                ipToInstanceIdMap.put(Address, instanceID);
                
                System.out.println("The VM worker with the DNS: " +  Address + " was added to the active VM Workers List.");
                exchange.sendResponseHeaders(200, response.length());
                OutputStream os = exchange.getResponseBody();
                os.write(response.getBytes());
                os.close();
             } else {
                LoadBalancer.sendResponse(exchange, 405, "");
             }
         }
     }

    static class LoadHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if ("POST".equals(exchange.getRequestMethod())) {
                handlePostRequest(exchange);
            } else {
                LoadBalancer.sendResponse(exchange, 405, "");
            }
        }

        private void handlePostRequest(HttpExchange exchange) throws IOException {
            String requestPath = exchange.getRequestURI().getPath();
            String query = exchange.getRequestURI().getRawQuery();
            Map<String, List<String>> requestHeaders = exchange.getRequestHeaders();
            String requestBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String requestId = UUID.randomUUID().toString();
            exchange.getResponseHeaders().add("Access-Control-Allow-Origin", "*");
            
            System.out.println("The request body is: " + requestBody);
            if (isPreflightRequest(exchange)) {
                handlePreflightRequest(exchange);
                return;
            }
            /*Map<String, Map<String, Integer>> result = dynamoMetrics();

        
        for (Map.Entry<String, Map<String, Integer>> entry : result.entrySet()) {
            System.out.println("RequestType: " + entry.getKey());
            for (Map.Entry<String, Integer> metric : entry.getValue().entrySet()) {
                System.out.println("  " + metric.getKey() + ": " + metric.getValue());
            }
        }*/
            double complexity = calculateComplexity(requestHeaders, requestPath.substring(1));
            System.out.println("Request received. ID: " + requestId);
            String workerUrl = getLeastLoadedWorkerUrl();
            System.out.println("The chosen VM was: " + workerUrl);

            if (currentGroupCPUUtilization < 60) {
                System.out.println(currentGroupCPUUtilization);
                handleVmRequest(exchange, requestPath, query, requestHeaders, requestBody, requestId, complexity, workerUrl);
                
            } else {
                String endpoint = requestPath.substring(1);
                if(endpoint.equals("raytracer")){
                    handleVmRequest(exchange, requestPath, query, requestHeaders, requestBody, requestId, complexity, workerUrl);
                }
                if(endpoint.equals("enhanceimage") || endpoint.equals("blurimage")){
                    sendToLambda(exchange, requestBody, endpoint);
                    cleanupMemory();
                }else{
                    System.out.println("Failed to send to random VM worker and request is not eligible to be sent to Lambda Worker.");
                }
            }
        }

        private boolean isPreflightRequest(HttpExchange exchange) {
            return exchange.getRequestMethod().equalsIgnoreCase("OPTIONS");
        }

        private void handlePreflightRequest(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().add("Access-Control-Allow-Methods", "GET, OPTIONS");
            exchange.getResponseHeaders().add("Access-Control-Allow-Headers", "Content-Type,Authorization");
            exchange.sendResponseHeaders(204, -1);
        }
        

        private void handleVmRequest(HttpExchange exchange, String requestPath, String query, Map<String, List<String>> requestHeaders,
                                     String requestBody, String requestId, double complexity, String workerUrl) throws IOException {
            try {
                HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(60))
                        .build();
                String uriString = buildUriString(workerUrl, requestPath, query);
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(uriString))
                        .header("Content-Type", "application/json")
                        .header("Request-ID", requestId)
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .timeout(Duration.ofSeconds(60))
                        .build();

                pendingRequests.push(new RequestInfo(requestId, workerUrl, complexity));

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                processResponse(exchange, response, requestId);

            } catch (Exception e) {
                e.printStackTrace();
                sendToRandomWorker(exchange, requestPath, query, requestBody, requestId, complexity);
                cleanupMemory();
            } finally {
                removeRequestFromStack(requestId);
            }
        }
        private Map<String, Map<String, Integer>> dynamoMetrics() {
            Map<String, Map<String, Integer>> aggregatedMetrics = new HashMap<>();
    
            for (String url : VM_WORKERS) {
                String fullUrl = url + "/dynamodb";
                HttpClient client = HttpClient.newHttpClient();
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(fullUrl))
                        .GET()
                        .build();
    
                try {
                    HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
    
                    if (response.statusCode() == 200) {
                        String responseBody = response.body();
                        System.out.println("Received response from " + fullUrl);
                        Map<String, Map<String, String>> parsedResponse = parseResponse(responseBody);
    
                        for (Map<String, String> metrics : parsedResponse.values()) {
                            String requestType = metrics.get("RequestType");
    
                            Map<String, Integer> requestMetrics = aggregatedMetrics.getOrDefault(requestType, new HashMap<>());
    
                            for (Map.Entry<String, String> entry : metrics.entrySet()) {
                                String metricName = entry.getKey();
                                String value = entry.getValue();
    
                                if (!metricName.equals("RequestType") && !metricName.equals("InstanceId")) {
                                    int metricValue = Integer.parseInt(value);
                                    requestMetrics.put(metricName, requestMetrics.getOrDefault(metricName, 0) + metricValue);
                                }
                            }
    
                            aggregatedMetrics.put(requestType, requestMetrics);
                        }
                    } else {
                        System.out.println("Request failed with status code " + response.statusCode() + " for " + fullUrl);
                    }
                } catch (IOException | InterruptedException e) {
                    e.printStackTrace();
                }
            }
    
            return aggregatedMetrics;
        }
    
        private static Map<String, Map<String, String>> parseResponse(String response) {
            Map<String, Map<String, String>> resultMap = new HashMap<>();
            Pattern pattern = Pattern.compile("\\{(.*?)\\}");
            Matcher matcher = pattern.matcher(response);
            int blockCount = 1;
            while (matcher.find()) {
                String[] pairs = matcher.group(1).split(", ");
                Map<String, String> attributeMap = new HashMap<>();
                for (String pair : pairs) {
                    String[] keyValue = pair.split("=");
                    String key = keyValue[0].trim();
                    String value = keyValue[1].trim();
                    
                    if (value.startsWith("N=") || value.startsWith("S=")) {
                        value = value.substring(2);
                    }
                    attributeMap.put(key, value);
                }
                resultMap.put("Block" + blockCount++, attributeMap);
            }
            return resultMap;
        }

        private void processResponse(HttpExchange exchange, HttpResponse<String> response, String requestId) throws IOException {
            int responseCode = response.statusCode();
            String responseBody = response.body();
            HttpHeaders responseHeaders = response.headers();
            requestId = responseHeaders.firstValue("Request-ID").orElse(null);

           
            LoadBalancer.sendResponse(exchange, responseCode, responseBody);
        }

        private void sendToRandomWorker(HttpExchange exchange, String requestPath, String query, String requestBody, String requestId, double complexity) throws IOException {
            int nextWorkerIndex = (int) (Math.random() * VM_WORKERS.length);
            String workerUrl = VM_WORKERS[nextWorkerIndex];
            try {
                HttpClient client = HttpClient.newHttpClient();
                String uriString = buildUriString(workerUrl, requestPath, query);
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(uriString))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                        .build();

                pendingRequests.push(new RequestInfo(requestId, workerUrl, complexity));

                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                processResponse(exchange, response, requestId);

            } catch (Exception e) {
                e.printStackTrace();
                String lambdaFunctionName = requestPath.substring(1);
                if(lambdaFunctionName.equals("enhanceimage") || lambdaFunctionName.equals("blurimage")){
                    sendToLambda(exchange, requestBody, lambdaFunctionName);
                    cleanupMemory();
                }else{
                    System.out.println("Failed to send to random VM worker and request is not eligible to be sent to Lambda Worker.");
                }
            }
        }

        private void sendToLambda(HttpExchange exchange, String requestBody, String functionName) throws IOException {
            LambdaClient lambdaClient = null;
            try {
                
                lambdaClient = LambdaClient.builder()
                        .credentialsProvider(AWS_CREDENTIALS)
                        .region(Region.EU_NORTH_1)
                        .build();
                
                String prefix = "data:image/jpeg;base64,";
                String base64WithoutPrefix = requestBody.substring(prefix.length());

                System.out.println("The function that will invoke lambda:" + functionName);
                        
                // Set up invocation request
                InvokeRequest invokeRequest = InvokeRequest.builder()
                        .functionName(functionName)
                        .payload(SdkBytes.fromUtf8String(base64WithoutPrefix))
                        .build();
    
                
                InvokeResponse invokeResponse = lambdaClient.invoke(invokeRequest);
    
                
                String lambdaResponse = invokeResponse.payload().asUtf8String();
                String responseWithLambdaInfo = String.format("Response from Lambda\n%s", lambdaResponse);
                String response = prefix + responseWithLambdaInfo;
    
                
                LoadBalancer.sendResponse(exchange, 200, response);
            } catch (LambdaException e) {
                
                System.err.println("Error invoking Lambda function: " + e.getMessage());
                LoadBalancer.sendResponse(exchange, 500, "Internal Server Error");
            } catch (SdkClientException e) {
               
                System.err.println("Error communicating with AWS Lambda service: " + e.getMessage());
                LoadBalancer.sendResponse(exchange, 500, "Internal Server Error");
            } finally {
               
                if (lambdaClient != null) {
                    System.out.println("Request redirected to Lambda Worker!");
                    lambdaClient.close();
                }
            }
        }

        private void removeRequestFromStack(String requestId) {
            Iterator<RequestInfo> iterator = pendingRequests.iterator();
            while (iterator.hasNext()) {
                RequestInfo requestInfo = iterator.next();
                if (requestInfo.getRequestId().equals(requestId)) {
                    iterator.remove();
                    System.out.println("Request popped from stack: " + requestId);
                    break;
                }
            }
        }
        
        private String getLeastLoadedWorkerUrl(){
            Map<String, Double> dummyvalue = fetchDummyvalue();//fazer a função calculateDynamoComplexityPerWorker
            Map<String, Double> totalComplexityPerWorker = calculateRequestComplexityPerWorker();
            for (Map.Entry<String, Double> entry : totalComplexityPerWorker.entrySet()) {
                String workerId = entry.getKey();
                Double totalComplexity = entry.getValue();
                System.out.println("Worker ID: " + workerId + ", Total Complexity: " + totalComplexity);
            }

            for (Map.Entry<String, Double> entry : dummyvalue.entrySet()) {
                String worker = entry.getKey();
                double additionalComplexity = entry.getValue();
                totalComplexityPerWorker.merge(worker, additionalComplexity, Double::sum);
            }

            return Collections.min(totalComplexityPerWorker.entrySet(), Map.Entry.comparingByValue()).getKey();
        }

        private Map<String, Double> calculateRequestComplexityPerWorker() {
            Map<String, Double> totalComplexityPerWorker = new HashMap<>();
            for (RequestInfo requestInfo : pendingRequests) {
                String workerUrl = requestInfo.getWorkerUrl();
                double complexity = requestInfo.getComplexity();
                totalComplexityPerWorker.merge(workerUrl, complexity, Double::sum);
            }
            return totalComplexityPerWorker;
        }
        private static void cleanupMemory() {
            
            System.gc();
    
            
        }

        private static Map<String, Double> fetchDummyvalue() {
            Map<String, Double> dummyMetrics = new HashMap<>();
            
            for (String url : VM_WORKERS) {
                
                dummyMetrics.put(url, 10.0);
            }
            return dummyMetrics;
        }

        private String buildUriString(String workerUrl, String requestPath, String query) {
            StringBuilder uriString = new StringBuilder(workerUrl).append("/").append(requestPath.substring(1));
            if (query != null && !query.isEmpty()) {
                uriString.append("?").append(query);
            }
            return uriString.toString();
        }
        

        private double calculateComplexity(Map<String, List<String>> requestHeaders, String endpoint) {

            
            String contentLengthStr = null;
            if (requestHeaders.containsKey("Content-length")) {
                List<String> contentLengthValues = requestHeaders.get("Content-length");

                
                if (!contentLengthValues.isEmpty()) {
                    
                    contentLengthStr = contentLengthValues.get(0);
                }
            }

            Double contentLengthValue = Double.parseDouble(contentLengthStr);

            
            System.out.println("Content-length: " + contentLengthValue);
 
            if(endpoint == "blurimage"){
                return 1.00 * contentLengthValue;
            }
            if(endpoint == "enhanceimage"){
                return 1.28 * contentLengthValue;
            }
            if(endpoint == "raytracer"){
                return 1.58 * contentLengthValue;
            }
                
            return 0.0;
        }
    }

    private static void sendResponse(HttpExchange exchange, int responseCode, String responseBody) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(responseCode, responseBody.length());
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(responseBody.getBytes());
        }
    }
}

class RequestInfo {
    private final String requestId;
    private final String workerUrl;
    private final double complexity;

    public RequestInfo(String requestId, String workerUrl, double complexity) {
        this.requestId = requestId;
        this.workerUrl = workerUrl;
        this.complexity = complexity;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getWorkerUrl() {
        return workerUrl;
    }

    public double getComplexity() {
        return complexity;
    }
}