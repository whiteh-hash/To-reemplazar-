package com.example.shizuku;

interface ICapitainShellService {
    void destroy() = 16777114;
    String execArgv(in String[] argv) = 1;
    int getUid() = 2;
    String getForegroundPackage() = 3;
}
