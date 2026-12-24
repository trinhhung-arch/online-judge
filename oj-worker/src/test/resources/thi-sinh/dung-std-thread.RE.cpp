#include <iostream>
#include <thread>
int main() { int a, b, tong = 0; std::cin >> a >> b; std::thread t([&] { tong = a + b; }); t.join(); std::cout << tong << "\n"; }
