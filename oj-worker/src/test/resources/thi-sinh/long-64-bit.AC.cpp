#include <bits/stdc++.h>
using namespace std;
int main() {
    long a, b;
    cin >> a >> b;
    long lon = a * 1000000007 * 1000;
    cout << lon / 1000000007 / 1000 + b;
}
