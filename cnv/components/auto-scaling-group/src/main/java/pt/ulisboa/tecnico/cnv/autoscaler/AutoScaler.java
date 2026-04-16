package pt.ulisboa.tecnico.cnv.autoscaler;

import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.services.ec2.model.TerminateInstancesRequest;
import software.amazon.awssdk.regions.Region;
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
import org.slf4j.Logger;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class AutoScaler {

    private static final AwsCredentialsProvider AWS_CREDENTIALS = DefaultCredentialsProvider.create();

    private static final String INSTANCE_TYPE = "t3.micro";
    /** EC2 security group id or name (set AWS_SECURITY_GROUP in .env). */
    private static final String SECURITY_GROUP_ID = requiredEnv("AWS_SECURITY_GROUP");
    /** EC2 key pair name (set AWS_KEYPAIR_NAME in .env). */
    private static final String KEY_NAME = requiredEnv("AWS_KEYPAIR_NAME");

    private static String requiredEnv(String key) {
        String v = System.getenv(key);
        if (v == null || v.trim().isEmpty()) {
            throw new IllegalStateException("Missing required environment variable: " + key);
        }
        return v.trim();
    }
    
    private static final int MIN_INSTANCES = 1;
    private static final int MAX_INSTANCES = 3;
    private static final double SCALE_UP_THRESHOLD = 60.0;
    private static final double SCALE_DOWN_THRESHOLD = 25.0;
    
    
    private static final Logger logger = LoggerFactory.getLogger(AutoScaler.class);

    public static void main(String[] args) {
        List<String> vmWorkerDNSList = new ArrayList<>(); // Array to store VM worker DNS names
        List<String> vmWorkerIDList = new ArrayList<>(); // Array to store VM worker instance IDs

        Ec2Client ec2 = Ec2Client.builder()
                                 .credentialsProvider(AWS_CREDENTIALS)
                                 .region(Region.EU_NORTH_1)
                                 .build();

        /*String currentInstanceId = getCurrentInstanceId();
        if (currentInstanceId == null) {
            logger.error("Failed to get the current instance ID.");
            return;
        }*/

        DescribeInstancesRequest requestEC2 = DescribeInstancesRequest.builder().build();
        List<Instance> runningInstances = new ArrayList<>();

        while (runningInstances.isEmpty()) {
            DescribeInstancesResponse response = ec2.describeInstances(requestEC2);
            List<Reservation> reservations = response.reservations();

            runningInstances.clear();

            for (Reservation reservation : reservations) {
                for (Instance instance : reservation.instances()) {
                    if (instance.state().nameAsString().equals("running") /*&& !instance.instanceId().equals(currentInstanceId)*/) {
                        runningInstances.add(instance);
                        System.out.println("DNS found:" + instance.publicDnsName());
                    }
                }
            }

            if (runningInstances.isEmpty()) {
                logger.info("Not enough running instances found. Retrying in 30 seconds...");
                try {
                    TimeUnit.SECONDS.sleep(30);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    logger.error("Thread was interrupted, failed to complete operation.", e);
                }
            }
        }

        int responseCode = 404;
        String loadBalancerDNS = "" ;
        String vmWorkerAMIId = "";

        
     
        for(int i = 0; i < runningInstances.size(); i++){
            Instance instance = runningInstances.get(i);
            String currentDNS = instance.publicDnsName();
            System.out.println("The current DNS is:" + currentDNS);
            try{
                HttpClient client = HttpClient.newBuilder()
                .build();
 
                String uriString = "http://" + currentDNS + ":8080/test";
                HttpRequest request = HttpRequest.newBuilder()
                                .uri(URI.create(uriString))
                                .header("Content-Type", "application/json")
                                .GET()
                                .build();
 
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
 
                responseCode = response.statusCode();
                String responseBody = response.body();
                HttpHeaders responseHeaders = response.headers();
                System.out.println("The response code is:" + responseCode);
                if(responseCode == 200){
                    loadBalancerDNS = currentDNS;
                    System.out.println("Load balancer found!");
                }
            }catch(Exception e){
                System.out.println("When a Loadbalancer is not found, a VM worker is! :)");
                vmWorkerDNSList.add(currentDNS);
                vmWorkerIDList.add(instance.instanceId());
                vmWorkerAMIId = instance.imageId();
            }
        }

        try {
            for (int i = 0; i < vmWorkerDNSList.size(); i++) {
                String vmWorkerDNS = vmWorkerDNSList.get(i);
                String vmWorkerID = vmWorkerIDList.get(i);
            
                System.out.println("The LB is about to be informed of the VM worker DNS " + vmWorkerDNS + "and the VM Worker ID " + vmWorkerID);
                informLoadBalancerAdd(loadBalancerDNS, vmWorkerDNS, vmWorkerID);
            }
        } catch (IOException | InterruptedException e) {
            logger.error("Failed to inform load balancer", e);
        }

        for (String vmWorkerDNS : vmWorkerDNSList) {
            logger.info("VM Worker DNS: " + vmWorkerDNS);
        }
        
        logger.info("Load Balancer DNS: " + loadBalancerDNS);

        ec2.close();

        long lastRunTime = System.currentTimeMillis();

        while(true){

            long currentTime = System.currentTimeMillis();

            if (currentTime - lastRunTime >= 60000) {// 60 seconds interval
                lastRunTime = currentTime;
                double AVGCPUUtilization = getCPUUtilization(AWS_CREDENTIALS, vmWorkerIDList);
                System.out.println("The CPU Utilization is: " + AVGCPUUtilization + "%");

                if (AVGCPUUtilization > SCALE_UP_THRESHOLD && vmWorkerIDList.size() < MAX_INSTANCES) {
                    // Scale up logic here
                    Ec2Client ec2_1 = Ec2Client.builder()
                                        .credentialsProvider(AWS_CREDENTIALS)
                                        .region(Region.EU_NORTH_1)
                                        .build();
                    String newVMDNS = scaleUp(ec2_1, vmWorkerAMIId, vmWorkerIDList);
                    vmWorkerDNSList.add(newVMDNS);

                    // Inform Load Balancer of new instance
                    try {
                        if (newVMDNS != null) {
                            String newInstanceID = vmWorkerIDList.get(vmWorkerIDList.size() - 1);
                            informLoadBalancerAdd(loadBalancerDNS, newVMDNS, newInstanceID);
                        } else {
                            logger.error("Failed to retrieve DNS of the new instance");
                        }
                    } catch (IOException | InterruptedException e) {
                        logger.error("Failed to inform Load Balancer of new instance", e);
                    }
                    ec2_1.close();

                }
                if (AVGCPUUtilization < SCALE_DOWN_THRESHOLD && vmWorkerIDList.size() > MIN_INSTANCES) {
                    // Scale down logic here
                    Ec2Client ec2_2 = Ec2Client.builder()
                                        .credentialsProvider(AWS_CREDENTIALS)
                                        .region(Region.EU_NORTH_1)
                                        .build();
                    List<String> recordVmWorkerIDList;
                    recordVmWorkerIDList = new ArrayList<>(vmWorkerIDList);
                    String removeVMDNS = scaleDown(ec2_2, vmWorkerIDList);

                    vmWorkerDNSList.remove(removeVMDNS);

                    // Inform Load Balancer to remove instance
                    try {
                        if (removeVMDNS != null) {
                            String removeInstanceID = recordVmWorkerIDList.get(0);
                            informLoadBalancerRemove(loadBalancerDNS, removeVMDNS, removeInstanceID);
                        } else {
                            logger.error("Failed to retrieve DNS of the new instance");
                        }
                    } catch (IOException | InterruptedException e) {
                        logger.error("Failed to inform Load Balancer to remove instance", e);
                    }
                    ec2_2.close();
                }
                else {
                    // Sleep for a short period to avoid busy-waiting
                    try {
                        TimeUnit.MILLISECONDS.sleep(100); // Sleep for 100 milliseconds
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        logger.error("Thread was interrupted, failed to complete operation.", e);
                    }
                }
            }
        }
       
    }

    public static double getCPUUtilization(AwsCredentialsProvider credentialsProvider, List<String> vmWorkerIDList) {
        CloudWatchClient cloudWatch = CloudWatchClient.builder()
            .credentialsProvider(credentialsProvider)
            .region(Region.EU_NORTH_1)
            .build();

        double totalCpuUtilization = 0.0;
        int instanceCount = 0;

        for (String instanceId : vmWorkerIDList) {
            GetMetricStatisticsRequest requestCW = GetMetricStatisticsRequest.builder()
                    .namespace("AWS/EC2")
                    .metricName("CPUUtilization")
                    .dimensions(
                            Dimension.builder()
                                    .name("InstanceId")
                                    .value(instanceId)
                                    .build()
                    )
                    .startTime(Instant.now().minusSeconds(60)) // Last minute
                    .endTime(Instant.now())
                    .period(60) // 1 minute interval
                    .statistics(Statistic.AVERAGE)
                    .build();

            GetMetricStatisticsResponse response = cloudWatch.getMetricStatistics(requestCW);
            List<Datapoint> dataPoints = response.datapoints();

            if (!dataPoints.isEmpty()) {
                double instanceCpuUtilization = dataPoints.stream()
                        .mapToDouble(Datapoint::average)
                        .average()
                        .orElse(0.0);
                totalCpuUtilization += instanceCpuUtilization;
                instanceCount++;
            }
        }

        cloudWatch.close();

        if (instanceCount > 0) {
            return totalCpuUtilization / instanceCount;
        } else {
            return 0.0;
        }
    }

    private static String getCurrentInstanceId() {
        String instanceId = null;
        try {
            instanceId = Files.readString(Paths.get("/var/lib/cloud/data/instance-id"));
        } catch (IOException e) {
            logger.error("Failed to read instance ID from metadata: " + e.getMessage(), e);
        }
        return instanceId;
    }

    private static void informLoadBalancerAdd(String loadBalancerDNS, String vmWorkerDNS, String vmWorkerID) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(60))
                        .build();

        String uriString = "http://" + loadBalancerDNS + ":8080/addinstance?" + vmWorkerDNS + "&" + vmWorkerID;
        HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(uriString))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(""))
                        .timeout(Duration.ofSeconds(60))
                        .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        int responseCode = response.statusCode();
        String responseBody = response.body();
        HttpHeaders responseHeaders = response.headers();

        if (responseCode == 200) {
            logger.info("The VM DNS and VM ID were sent to the Load Balancer successfully.");
        } else {
            logger.error("Failed to send VM DNS to Load Balancer. Response Code: " + responseCode);
            logger.error("Response Body: " + responseBody);
        }
    }

    private static void informLoadBalancerRemove(String loadBalancerDNS, String vmWorkerDNS, String removeInstanceID) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(60))
                        .build();

        String uriString = "http://" + loadBalancerDNS + ":8080/removeinstance?" + vmWorkerDNS + "&" + removeInstanceID;
        HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(uriString))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(""))
                        .timeout(Duration.ofSeconds(60))
                        .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        int responseCode = response.statusCode();
        String responseBody = response.body();
        HttpHeaders responseHeaders = response.headers();

        if (responseCode == 200) {
            logger.info("The VM DNS and VM ID were sent to the Load Balancer successfully.");
        } else {
            logger.error("Failed to send VM DNS to Load Balancer. Response Code: " + responseCode);
            logger.error("Response Body: " + responseBody);
        }
    }

    private static String scaleUp(Ec2Client ec2, String AMI_ID, List<String> vmWorkerIDList) {
        RunInstancesRequest runRequest = RunInstancesRequest.builder()
                .imageId(AMI_ID)
                .instanceType(INSTANCE_TYPE)
                .securityGroupIds(SECURITY_GROUP_ID)
                .keyName(KEY_NAME)
                .minCount(1)
                .maxCount(1)
                .build();
    
        RunInstancesResponse runResponse = ec2.runInstances(runRequest);
        String newInstanceId = runResponse.instances().get(0).instanceId();
        vmWorkerIDList.add(newInstanceId);
        logger.info("Scaled up: New instance ID: " + newInstanceId);
        
        // Wait for the instance to be in a running state and get its DNS name
        String newInstanceDns = getInstanceDns(ec2, newInstanceId);

        return newInstanceDns;
    }
    
    private static String getInstanceDns(Ec2Client ec2, String instanceId) {
        DescribeInstancesRequest describeRequest = DescribeInstancesRequest.builder()
                .instanceIds(instanceId)
                .build();
    
        String instanceDns = null;
        boolean instanceRunning = false;
    
        // Polling to wait until the instance is in running state
        while (!instanceRunning) {
            DescribeInstancesResponse describeResponse = ec2.describeInstances(describeRequest);
            Instance instance = describeResponse.reservations().get(0).instances().get(0);
            String state = instance.state().nameAsString();
    
            if ("running".equals(state)) {
                instanceDns = instance.publicDnsName();
                instanceRunning = true;
            } else {
                try {
                    Thread.sleep(5000); // Wait for 5 seconds before polling again
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    logger.error("Thread was interrupted while waiting for instance to run.", e);
                    return null;
                }
            }
        }
        return instanceDns;
    }    

    private static String scaleDown(Ec2Client ec2, List<String> vmWorkerIDList) {
        String dnsNameToTerminate = null;
        if (!vmWorkerIDList.isEmpty()) {
            if (!vmWorkerIDList.isEmpty()) {
                String instanceIdToTerminate = vmWorkerIDList.get(0);
                // Get the public DNS name of the instance to be terminated
                dnsNameToTerminate = getInstanceDns(ec2, instanceIdToTerminate);
                
                if (dnsNameToTerminate != null) {
                    TerminateInstancesRequest terminateRequest = TerminateInstancesRequest.builder()
                            .instanceIds(instanceIdToTerminate)
                            .build();
                    ec2.terminateInstances(terminateRequest);
                    
                    // Remove the terminated instance ID and its DNS name from the respective lists
                    vmWorkerIDList.remove(instanceIdToTerminate);
            
                    System.out.println("Terminated instance: " + instanceIdToTerminate);
                    System.out.println("Terminated instance DNS: " + dnsNameToTerminate);
                } else {
                    System.out.println("Failed to get DNS for instance: " + instanceIdToTerminate);
                }
            } else {
                System.out.println("No VM worker instances to terminate.");
            }
        }

        return dnsNameToTerminate;
    }

    private static List<Instance> getRunningInstances(Ec2Client ec2) {
        DescribeInstancesResponse response = ec2.describeInstances();
        List<Instance> runningInstances = new ArrayList<>();
        for (Reservation reservation : response.reservations()) {
            for (Instance instance : reservation.instances()) {
                if (instance.state().nameAsString().equals("running")) {
                    runningInstances.add(instance);
                }
            }
        }
        return runningInstances;
    }
}

