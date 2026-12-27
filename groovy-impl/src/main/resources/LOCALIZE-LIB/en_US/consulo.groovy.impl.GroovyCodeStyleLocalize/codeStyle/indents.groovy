def foo(int arg) {
  label1:
  for (i in 1..10) {
    label2:
    foo(i)
  }
  return Math.max(arg,
      0)
}
