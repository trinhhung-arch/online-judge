import sys
sys.set_int_max_str_digits(0)
a, b = map(int, input().split())
assert len(str(10 ** 5000)) == 5001
print(a + b)
