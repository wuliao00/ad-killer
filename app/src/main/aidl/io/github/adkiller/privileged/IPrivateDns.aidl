package io.github.adkiller.privileged;

// Narrow separate UserService: no arbitrary setting name, shell command, URL, or automation method.
interface IPrivateDns {
    void destroy() = 16777114;
    String read() = 1;
    String change(String expected, String target) = 2;
}
