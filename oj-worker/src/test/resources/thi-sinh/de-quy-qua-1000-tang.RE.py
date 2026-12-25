def sau(n):
    return 0 if n == 0 else 1 + sau(n - 1)


a, b = map(int, input().split())
print(a + b + sau(5000) - 5000)
