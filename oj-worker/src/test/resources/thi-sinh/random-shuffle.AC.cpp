#include <bits/stdc++.h>
using namespace std;
int main() {
    vector<int> v(2);
    cin >> v[0] >> v[1];
    random_shuffle(v.begin(), v.end());
    cout << v[0] + v[1];
}
