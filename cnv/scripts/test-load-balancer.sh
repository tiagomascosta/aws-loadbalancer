#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/config.sh"

# Requesting an instance reboot.
aws ec2 reboot-instances --instance-ids "$(cat "$SCRIPT_DIR/instanceLB.id")"
echo "Rebooting instance to test web server auto-start."

sleep 1

while ! nc -z "$(cat "$SCRIPT_DIR/instanceLB.dns")" 8080; do
	echo "Waiting for $(cat "$SCRIPT_DIR/instanceLB.dns"):8080..."
	sleep 0.5
done

echo "Sending a query!"
curl "$(cat "$SCRIPT_DIR/instanceLB.dns"):8080/test?testing-after-reboot"
