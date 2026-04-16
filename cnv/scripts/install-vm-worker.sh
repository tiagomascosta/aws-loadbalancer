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
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" $cmd

# Download and extract Maven.
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" "wget https://downloads.apache.org/maven/maven-3/${MAVEN_VERSION}/binaries/apache-maven-${MAVEN_VERSION}-bin.tar.gz"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" "tar xf apache-maven-${MAVEN_VERSION}-bin.tar.gz"

# Move Maven to /usr/share directory.
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" "sudo mv apache-maven-${MAVEN_VERSION} /usr/share/maven"

# Add Maven to PATH.
cmd="echo 'export PATH=/usr/share/maven/bin:$PATH' >> ~/.bashrc"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" $cmd

# Reload bashrc to apply changes.
cmd="source ~/.bashrc"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" $cmd

# Upload web server zip file.
scp -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" "$COMPONENTS_DIR/vm-worker.zip" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")":/home/ec2-user/

# Unzip web server.
cmd="unzip /home/ec2-user/vm-worker.zip -d /home/ec2-user/"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" $cmd 

# Change to the apropriate directory and run mvn
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" "cd /home/ec2-user/vm-worker/; mvn clean package"

cmd="sudo sh -c 'echo \"cd /home/ec2-user/vm-worker/ && java -cp webserver/target/webserver-1.0.0-SNAPSHOT-jar-with-dependencies.jar -javaagent:javassist/target/JavassistWrapper-1.0-jar-with-dependencies.jar=ICount:pt:output pt.ulisboa.tecnico.cnv.webserver.WebServer\" >> /etc/rc.local'; sudo chmod +x /etc/rc.local"
ssh -o StrictHostKeyChecking=no -i "$AWS_EC2_SSH_KEYPAR_PATH" ec2-user@"$(cat "$SCRIPT_DIR/instanceVM.dns")" "$cmd"
