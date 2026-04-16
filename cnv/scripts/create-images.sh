#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/config.sh"

# Step 1: launch a vm instance.
"$SCRIPT_DIR/launch-vm-worker.sh"

# Step 2: launch a load balancer instance.
"$SCRIPT_DIR/launch-load-balancer.sh"

# Step 3: install software in the VM instance.
"$SCRIPT_DIR/install-vm-worker.sh"

# Step 4: install software in the load balancer instance.
"$SCRIPT_DIR/install-load-balancer.sh"

# Step 5: test VM instance.
"$SCRIPT_DIR/test-vm-worker.sh"

# Step 6: test load balancer instance.
"$SCRIPT_DIR/test-load-balancer.sh"

# Step 7: create VM image (AMI).
aws ec2 create-image --instance-id "$(cat "$SCRIPT_DIR/instanceVM.id")" --name VM-Worker-Image | jq -r .ImageId > "$SCRIPT_DIR/imageVM.id"
echo "New VM image with id $(cat "$SCRIPT_DIR/imageVM.id")."

# Step 8: Wait for image to become available.
echo "Waiting for image to be ready... (this can take a couple of minutes)"
aws ec2 wait image-available --filters Name=name,Values=VM-Worker-Image
echo "Waiting for image to be ready... done! \o/"

# Step 9: create load balancer image (AMI).
aws ec2 create-image --instance-id "$(cat "$SCRIPT_DIR/instanceLB.id")" --name Load-Balancer-Image | jq -r .ImageId > "$SCRIPT_DIR/imageLB.id"
echo "New VM image with id $(cat "$SCRIPT_DIR/imageLB.id")."

# Step 10: Wait for image to become available.
echo "Waiting for image to be ready... (this can take a couple of minutes)"
aws ec2 wait image-available --filters Name=name,Values=Load-Balancer-Image
echo "Waiting for image to be ready... done! \o/"

# Step 11: terminate the vm instance.
aws ec2 terminate-instances --instance-ids "$(cat "$SCRIPT_DIR/instanceVM.id")"

# Step 12: terminate the load balancer instance.
aws ec2 terminate-instances --instance-ids "$(cat "$SCRIPT_DIR/instanceLB.id")"
