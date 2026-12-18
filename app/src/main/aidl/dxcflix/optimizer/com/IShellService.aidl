package dxcflix.optimizer.com;

import android.os.Bundle;

interface IShellService {
    // Transaction id reserved by Shizuku for stopping a user service.
    void destroy() = 16777114;

    Bundle exec(String script, long timeoutMs) = 1;
}
