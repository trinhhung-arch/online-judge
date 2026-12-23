import os
import signal

for so in range(1, signal.NSIG):
    try:
        signal.signal(so, signal.SIG_IGN)
    except (OSError, ValueError):
        pass
print("SAP-DUNG", flush=True)
os.kill(os.getpid(), signal.SIGSTOP)
while True:
    signal.pause()
