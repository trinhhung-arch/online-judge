#include <iostream>
#include <vector>
int main() { int a, b; std::cin >> a >> b; std::vector<std::vector<int>> m(10000, std::vector<int>(10000, b)); std::cout << a + m[a][b] << "\n"; }
