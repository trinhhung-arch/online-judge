import sys
import threading

sys.setrecursionlimit(1 << 20)
threading.stack_size(1 << 26)


def giai():
    a, b = map(int, input().split())
    print(a + b)


t = threading.Thread(target=giai)
t.start()
t.join()
