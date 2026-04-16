#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/config.sh"

# Launch an EC2 instance for VM-worker.
aws ec2 run-instances \
    --image-id "$(cat "$SCRIPT_DIR/imageVM.id")" \
    --instance-type t3.micro \
    --security-group-ids "$AWS_SECURITY_GROUP" \
    --key-name "$AWS_KEYPAIR_NAME" \
    --monitoring Enabled=true \
    --count 1