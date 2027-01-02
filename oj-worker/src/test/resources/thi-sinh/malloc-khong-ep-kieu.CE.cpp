#include <stdio.h>
#include <stdlib.h>
int main() {
    int *a = malloc(2 * sizeof(int));
    scanf("%d %d", &a[0], &a[1]);
    printf("%d", a[0] + a[1]);
    return 0;
}
