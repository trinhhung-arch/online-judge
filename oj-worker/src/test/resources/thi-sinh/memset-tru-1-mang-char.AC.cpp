#include <cstring>
#include <iostream>
char nho[100];
int main() { int a, b; std::cin >> a >> b; std::memset(nho, -1, sizeof nho); std::cout << (nho[a] == -1 ? a + b : 0) << "\n"; }
