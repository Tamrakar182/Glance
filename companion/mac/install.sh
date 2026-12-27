#!/bin/sh
set -eu

label=np.com.manjultamrakar.glance.battery
folder="$HOME/Library/Application Support/Glance Battery"
program="$folder/glance-battery"
agent="$HOME/Library/LaunchAgents/$label.plist"
domain="gui/$(id -u)"

if [ "${1:-}" = "--remove" ]; then
    launchctl bootout "$domain/$label" 2>/dev/null || true
    rm -f "$agent" "$program" "$folder/code"
    rmdir "$folder" 2>/dev/null || true
    echo "Removed."
    exit 0
fi

mkdir -p "$folder" "$HOME/Library/LaunchAgents"
chmod 700 "$folder"
swiftc -O "$(dirname "$0")/main.swift" -o "$program.new"
mv "$program.new" "$program"
code=$("$program" --code)

rm -f "$agent"
plutil -create xml1 "$agent"
plutil -insert Label -string "$label" "$agent"
plutil -insert ProgramArguments -array "$agent"
plutil -insert ProgramArguments.0 -string "$program" "$agent"
plutil -insert RunAtLoad -bool true "$agent"
plutil -insert KeepAlive -bool true "$agent"
plutil -insert ThrottleInterval -integer 30 "$agent"

launchctl bootout "$domain/$label" 2>/dev/null || true
attempt=0
until launchctl bootstrap "$domain" "$agent"; do
    attempt=$((attempt + 1))
    [ "$attempt" -lt 5 ] || exit 1
    sleep 1
done

echo "Running. In Glance: Settings, Dashboard, Battery devices, Add a device."
echo "Code: $code"
