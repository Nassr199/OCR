#!/usr/bin/env bash
# What is known of an emulator's own end, for whoever reads the run: gone.sh <file>. The machine's words, what memory was left, and,
# where the emulator's program fell over, where in it that was (its threads' calls as far as they have names, the instruction, the
# registers).
out=$1
{
  sudo dmesg | tail -30; echo; free -m; echo; pgrep -af "qemu|emulator" | cut -c1-200; echo
  sudo journalctl --no-pager --since "6 min ago" 2>/dev/null | grep -viE "apparmor|audit|CRON|sudo" | tail -80
} > "$out" 2>&1
command -v coredumpctl > /dev/null || exit 0
for k in $(seq 1 20); do sudo coredumpctl list --no-legend 2>/dev/null | grep -aq qemu && break; sleep 3; done
sudo coredumpctl list --no-legend 2>/dev/null | grep -aq qemu || exit 0
sudo apt-get -qq update > /dev/null 2>&1; sudo apt-get -qq install -y gdb > /dev/null 2>&1
cat > /tmp/gone.gdb <<'G'
set pagination off
set print thread-events off
bt 40
info registers
x/40i $pc-90
info symbol $pc
info proc mappings
G
{ echo; echo "=== where it fell"; sudo timeout 300 coredumpctl debug qemu-system-x86 --debugger-arguments="-batch -x /tmp/gone.gdb" 2>&1 | grep -avE "^\[New LWP|^warning|debuginfod|^Download" | cut -c1-260 | head -260; } >> "$out"
