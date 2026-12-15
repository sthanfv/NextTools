package com.nexttools.app.core.privilege;

/**
 * Contrato AIDL oficial para el UserService de Shizuku (Nivel 2 · uid 2000).
 * Todas las llamadas se validan mediante lista blanca estricta de argumentos sin intérprete shell.
 */
interface IShellUserService {
    void destroy() = 16777114;
    String executeCommand(in String[] args) = 1;
}
