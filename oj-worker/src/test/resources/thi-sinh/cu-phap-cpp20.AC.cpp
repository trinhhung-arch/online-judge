#include <bits/stdc++.h>
using namespace std;
struct Diem {
    int x, y;
    auto operator<=>(const Diem &) const = default;
};
int main() {
    vector<int> v(istream_iterator<int>(cin), {});
    ranges::sort(v, greater{});
    set<Diem> s{{v[0], v[1]}};
    auto [x, y] = *s.begin();
    cout << (s.contains({4, 3}) ? x + y : 0);
}
