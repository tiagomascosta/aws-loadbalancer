#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/config.sh"

# Run new instance.
aws ec2 run-instances \
	--image-id resolve:ssm:/aws/service/ami-amazon-linux-latest/amzn2-ami-hvm-x86_64-gp2 \
	--instance-type t3.micro \
	--key-name "$AWS_KEYPAIR_NAME" \
	--security-group-ids "$AWS_SECURITY_GROUP" \
	--monitoring Enabled=true | jq -r ".Instances[0].InstanceId" > "$SCRIPT_DIR/instanceLB.id"
echo "New instance with id $(cat "$SCRIPT_DIR/instanceLB.id")."

# Wait for instance to be running.
aws ec2 wait instance-running --instance-ids "$(cat "$SCRIPT_DIR/instanceLB.id")"
echo "New instance with id $(cat "$SCRIPT_DIR/instanceLB.id") is now running."

# Extract DNS nane.
aws ec2 describe-instances \
	--instance-ids "$(cat "$SCRIPT_DIR/instanceLB.id")" | jq -r ".Reservations[0].Instances[0].NetworkInterfaces[0].PrivateIpAddresses[0].Association.PublicDnsName" > "$SCRIPT_DIR/instanceLB.dns"
echo "New instance with id $(cat "$SCRIPT_DIR/instanceLB.id") has address $(cat "$SCRIPT_DIR/instanceLB.dns")."

# Wait for instance to have SSH ready.
while ! nc -z "$(cat "$SCRIPT_DIR/instanceLB.dns")" 22; do
	echo "Waiting for $(cat "$SCRIPT_DIR/instanceLB.dns"):22 (SSH)..."
	sleep 0.5
done
echo "New instance with id $(cat "$SCRIPT_DIR/instanceLB.id") is ready for SSH access."
