#!/bin/bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck disable=SC1091
source "$SCRIPT_DIR/config.sh"

aws ec2 reboot-instances --instance-ids "$(cat "$SCRIPT_DIR/instanceVM.id")"
echo "Rebooting instance to test web server auto-start."

sleep 1

while ! nc -z "$(cat "$SCRIPT_DIR/instanceVM.dns")" 8000; do
	echo "Waiting for $(cat "$SCRIPT_DIR/instanceVM.dns"):8000..."
	sleep 0.5
done

echo "Sending a query!"
curl "$(cat "$SCRIPT_DIR/instanceVM.dns"):8000/test?testing-after-reboot"
