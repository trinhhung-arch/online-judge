#include <bits/stdc++.h>
using namespace std;
int main() {
    long long a, b;
    cin >> a >> b;
    __int128 lon = (__int128)a * 1000000000000000000LL * 1000;
    cout << (long long)(lon / 1000 / 1000000000000000000LL) + b;
}
