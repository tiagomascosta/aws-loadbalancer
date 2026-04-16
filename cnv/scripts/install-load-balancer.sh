#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/config.sh"

COMPONENTS_DIR="$(cd "$SCRIPT_DIR/../components" && pwd)"

# Define Maven version
MAVEN_VERSION="3.9.6"

# Install java.
cmd="sudo yum update -y; sudo yum install java-11-amazon-corretto.x86_64 -y;"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" $cmd

# Download and extract Maven.
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" "wget https://downloads.apache.org/maven/maven-3/${MAVEN_VERSION}/binaries/apache-maven-${MAVEN_VERSION}-bin.tar.gz"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" "tar xf apache-maven-${MAVEN_VERSION}-bin.tar.gz"

# Move Maven to /usr/share directory.
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" "sudo mv apache-maven-${MAVEN_VERSION} /usr/share/maven"

# Add Maven to PATH.
cmd="echo 'export PATH=/usr/share/maven/bin:$PATH' >> ~/.bashrc"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" $cmd

# Reload bashrc to apply changes.
cmd="source ~/.bashrc"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" $cmd

# Upload load balancer zip (create with: cd components && zip -r load-balancer.zip load-balancer/)
scp -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" "$COMPONENTS_DIR/load-balancer.zip" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")":/home/ec2-user/

# Unzip web server.
cmd="unzip /home/ec2-user/load-balancer.zip -d /home/ec2-user/"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" $cmd

# Change to the apropriate directory and run mvn
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" "cd /home/ec2-user/load-balancer/; mvn clean package"

cmd="sudo sh -c 'echo \"cd /home/ec2-user/load-balancer/ && java -cp target/loadbalancer-1.0-SNAPSHOT-jar-with-dependencies.jar pt.ulisboa.tecnico.cnv.loadbalancer.LoadBalancer\" >> /etc/rc.local'; sudo chmod +x /etc/rc.local"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceLB.dns")" "$cmd"
