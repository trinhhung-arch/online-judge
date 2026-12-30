#include <bits/stdc++.h>
#include <ext/pb_ds/assoc_container.hpp>
#include <ext/pb_ds/tree_policy.hpp>
using namespace std;
using namespace __gnu_pbds;
int main() {
    tree<int, null_type, less<int>, rb_tree_tag, tree_order_statistics_node_update> cay;
    int x;
    while (cin >> x) cay.insert(x);
    cout << *cay.find_by_order(0) + *cay.find_by_order(1);
}
