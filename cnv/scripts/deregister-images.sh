#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/config.sh"

if [ -f "$SCRIPT_DIR/imageVM.id" ]; then
    IMAGE_VM_ID=$(cat "$SCRIPT_DIR/imageVM.id")
    if [ -n "$IMAGE_VM_ID" ]; then
        aws ec2 deregister-image --image-id "$IMAGE_VM_ID"
        echo "Deregistered VM image with ID: $IMAGE_VM_ID"
    else
        echo "imageVM.id file is empty."
    fi
else
    echo "imageVM.id file does not exist."
fi

if [ -f "$SCRIPT_DIR/imageLB.id" ]; then
    IMAGE_LB_ID=$(cat "$SCRIPT_DIR/imageLB.id")
    if [ -n "$IMAGE_LB_ID" ]; then
        aws ec2 deregister-image --image-id "$IMAGE_LB_ID"
        echo "Deregistered Load Balancer image with ID: $IMAGE_LB_ID"
    else
        echo "imageLB.id file is empty."
    fi
else
    echo "imageLB.id file does not exist."
fi
