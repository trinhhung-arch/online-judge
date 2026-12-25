#include <cstdio>
int main() { char c; int tong = 0; while ((c = getchar()) != EOF) if (c >= '0' && c <= '9') tong += c - '0'; printf("%d\n", tong); }
