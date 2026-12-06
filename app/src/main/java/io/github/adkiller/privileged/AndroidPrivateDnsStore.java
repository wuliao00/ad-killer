package io.github.adkiller.privileged;

import android.content.ContentResolver;
import android.provider.Settings;
import io.github.adkiller.core.PrivateDnsState;
import io.github.adkiller.core.PrivateDnsTransaction;

/** Uses the two public Settings.Global provider entry points, not shell commands or hidden writes.
 * Requires the caller's actual shell/root provider authority. The ordinary app declares no write permission. */
public final class AndroidPrivateDnsStore implements PrivateDnsTransaction.Backend {
    private static final String MODE="private_dns_mode",HOST="private_dns_specifier";
    private final ContentResolver resolver;
    public AndroidPrivateDnsStore(ContentResolver resolver){this.resolver=resolver;}
    @Override public PrivateDnsState read(){
        PrivateDnsState first=pair(),second=pair();
        if(!first.equals(second))throw new IllegalStateException("DNS settings changed while reading");
        return second;
    }
    private PrivateDnsState pair(){return new PrivateDnsState(Settings.Global.getString(resolver,MODE),Settings.Global.getString(resolver,HOST));}
    @Override public void host(String value){if(!Settings.Global.putString(resolver,HOST,value))throw new IllegalStateException("DNS provider refused hostname write");}
    @Override public void mode(String value){if(!Settings.Global.putString(resolver,MODE,value))throw new IllegalStateException("DNS provider refused mode write");}
}
