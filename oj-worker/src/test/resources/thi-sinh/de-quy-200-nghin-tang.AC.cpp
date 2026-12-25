#include <iostream>
int sau(int n) { volatile char dem[64]; dem[n % 64] = 1; return n == 0 ? 0 : sau(n - 1) + dem[n % 64]; }
int main() { int a, b; std::cin >> a >> b; std::cout << (sau(200000) == 200000 ? a + b : 0) << "\n"; }
