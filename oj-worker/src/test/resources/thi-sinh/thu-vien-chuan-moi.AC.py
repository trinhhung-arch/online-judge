from bisect import bisect_left
from functools import cache
from itertools import pairwise
from math import gcd, isqrt

@cache
def tong(x, y):
    return x + y

a, b = map(int, input().split())
assert list(pairwise([1, 2, 3])) == [(1, 2), (2, 3)] and gcd(4, 6, 8) == 2 and isqrt(17) == 4
assert bisect_left([(1, "a"), (3, "b")], 3, key=lambda x: x[0]) == 1
print(tong(a, b))
