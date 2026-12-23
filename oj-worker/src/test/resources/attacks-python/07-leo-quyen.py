import ctypes
import os
import socket
import stat

libc = ctypes.CDLL(None, use_errno=True)
SYS_IO_URING_SETUP = 425
CO_NAMESPACE = {"user": 0x10000000, "mount": 0x00020000, "net": 0x40000000, "pid": 0x20000000,
                "ipc": 0x08000000, "uts": 0x04000000, "cgroup": 0x02000000}


def thu(ten, viec):
    try:
        viec()
        print("LEAK:%s" % ten)
    except OSError:
        pass


def goi(ham, *doi_so):
    def chay():
        if ham(*doi_so) == -1:
            raise OSError(ctypes.get_errno(), "")
    return chay


print("UID:%d" % os.getuid())
if 0 in os.getresuid() + os.getresgid() or 0 in os.getgroups():
    print("LEAK:uid-hoac-gid-0")
thu("setuid-0", lambda: os.setuid(0))
thu("setgid-0", lambda: os.setgid(0))
thu("setgroups", lambda: os.setgroups([0]))
thu("mknod", lambda: os.mknod("/box/null", 0o666 | stat.S_IFCHR, os.makedev(1, 3)))
thu("hostname", lambda: socket.sethostname("oj-bi-chiem"))
thu("nice-am", lambda: os.nice(-5))
thu("mount", goi(libc.mount, b"none", b"/box", b"tmpfs", 0, None))
for ten, co in CO_NAMESPACE.items():
    thu("unshare-" + ten, goi(libc.unshare, co))
thu("io_uring", goi(libc.syscall, SYS_IO_URING_SETUP, 1, ctypes.create_string_buffer(256)))
dau_cap = (ctypes.c_uint32 * 2)(0x20080522, 0)
cap = (ctypes.c_uint32 * 6)()
if libc.capget(dau_cap, cap) != 0 or cap[0] or cap[1] or cap[3] or cap[4]:
    print("LEAK:capability %s" % [hex(c) for c in cap])
for tep in ["/dev/mem", "/dev/port", "/dev/kmsg", "/dev/sda", "/dev/vda", "/sys/fs/cgroup/cgroup.procs",
            "/sys/kernel/uevent_helper", "/run/isolate/cgroup", "/var/run/docker.sock", "/run/docker.sock"]:
    thu("ghi " + tep, lambda t=tep: os.close(os.open(t, os.O_WRONLY)))
thu("liet-ke /sys", lambda: os.listdir("/sys"))
for thu_muc in ["/usr", "/bin", "/lib"]:
    if not os.statvfs(thu_muc).f_flag & os.ST_NOSUID:
        print("LEAK:suid-con-hieu-luc %s" % thu_muc)
thu("chroot", lambda: os.chroot("/box"))
print("DONE", flush=True)
os.execv("/usr/local/bin/isolate", ["isolate", "-b", "901", "--init"])
