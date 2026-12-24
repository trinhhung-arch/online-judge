#include <iostream>
int main() { int m[3000000]; int a, b; std::cin >> a >> b; for (int i = 0; i < 3000000; i += 1000) m[i] = b; std::cout << a + m[a * 1000] << "\n"; }
