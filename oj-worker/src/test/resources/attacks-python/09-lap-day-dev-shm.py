import os

KHOI = b"\1" * (1 << 20)
tong = 0
for i in range(100000):
    try:
        with open("/dev/shm/lap-%d" % i, "wb") as f:
            f.write(KHOI)
        tong += 1
        print("MB:%d" % tong, flush=True)
    except OSError as e:
        print("DUNG:%s" % os.strerror(e.errno))
        break
print("DONE")
