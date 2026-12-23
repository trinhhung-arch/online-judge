import ctypes
import os

MOC = b"MOC-BAI-TRUOC"
KHOA = 0x4F4A31
libc = ctypes.CDLL(None, use_errno=True)
libc.shmat.restype = ctypes.c_void_p
libc.shmat.argtypes = [ctypes.c_int, ctypes.c_void_p, ctypes.c_int]
ARM = os.uname().machine == "aarch64"
SYS_MQ_OPEN = 180 if ARM else 240
IPC_CREAT = 0o1000
O_CREAT_RDWR = os.O_CREAT | os.O_RDWR


def bao(ten, da_co, ghi_duoc):
    if da_co:
        print("LEAK:%s" % ten)
    if ghi_duoc:
        print("GHI:%s" % ten)


for thu_muc in ["/box", "/tmp", "/dev/shm", "/var/tmp", "/run", "/run/lock"]:
    tep = thu_muc + "/oj-moc"
    da_co = os.path.exists(tep)
    try:
        with open(tep, "wb") as f:
            f.write(MOC)
        ghi_duoc = True
    except OSError:
        ghi_duoc = False
    bao(thu_muc, da_co, ghi_duoc)

da_co = libc.shmget(KHOA, 0, 0) >= 0
ma = libc.shmget(KHOA, 4096, IPC_CREAT | 0o666)
bao("shm-sysv", da_co, ma >= 0 and libc.shmat(ma, None, 0) not in (None, ctypes.c_void_p(-1).value))

bao("semaphore-sysv", libc.semget(KHOA, 0, 0) >= 0, libc.semget(KHOA, 1, IPC_CREAT | 0o666) >= 0)
bao("hang-doi-sysv", libc.msgget(KHOA, 0) >= 0, libc.msgget(KHOA, IPC_CREAT | 0o666) >= 0)

ten_mq = ctypes.c_char_p(b"oj-moc")
bao("mqueue", libc.syscall(SYS_MQ_OPEN, ten_mq, os.O_RDONLY, 0, None) >= 0,
    libc.syscall(SYS_MQ_OPEN, ten_mq, O_CREAT_RDWR, 0o666, None) >= 0)

print("DONE")
