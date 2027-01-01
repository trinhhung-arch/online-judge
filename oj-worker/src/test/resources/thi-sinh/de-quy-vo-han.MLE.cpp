#include <bits/stdc++.h>
using namespace std;
int dem(int n) {
    volatile int o[64];
    o[n % 64] = n;
    return dem(n + 1) + o[n % 64];
}
int main() {
    cout << dem(1);
}
