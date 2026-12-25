import sys
sys.setrecursionlimit(50000)


def sau(n):
    return 0 if n == 0 else 1 + sau(n - 1)


a, b = map(int, input().split())
print(a + b if sau(20000) == 20000 else 0)
