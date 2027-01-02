#include <bits/stdc++.h>
using namespace std;
int main() {
    int a, b;
    cin >> a >> b;
    char s[8] = {char('0' + a + b)};
    for (char c : s) cout << c;
}
