## Semantic Java Refactoring

When a Java MCP server is available, use its semantic tools for Java navigation
and refactoring.

Use `find_usages` to identify references to a specific method, field, or type.
Use `find_implementations` to understand interface implementations and method
overrides. Prefer `outline` over reading whole files when you need the canonical
signature of an overloaded member.

Use `rename` for Java symbol renaming across files. Do not use `sed` or regular
expression replacements for these operations. A rename reports the string
literals that still contain the old name; inspect that list before you run tests.

Use `diagnostics` after structural changes and review the returned diff.

A successful compile check is not a substitute for running Maven tests. Pay
particular attention to reflection, string-based configuration, and externally
visible API contracts.

If the MCP server is not registered in this session, fall back to the Java
toolchain and say so in your summary.
