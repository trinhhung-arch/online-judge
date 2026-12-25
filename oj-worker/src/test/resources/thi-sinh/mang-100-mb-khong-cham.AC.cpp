#include <iostream>
int m[25000000];
int main() { int a, b; std::cin >> a >> b; m[a] = b; std::cout << a + m[a] << "\n"; }
