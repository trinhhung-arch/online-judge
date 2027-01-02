import sys
a, b = map(int, input().split())
print("đang gỡ lỗi: tổng của", a, "và", b, file=sys.stderr)
print(a + b)
