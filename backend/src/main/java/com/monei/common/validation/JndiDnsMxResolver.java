package com.monei.common.validation;

import jakarta.annotation.PreDestroy;
import java.util.Hashtable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.naming.CommunicationException;
import javax.naming.Context;
import javax.naming.NameNotFoundException;
import javax.naming.NamingException;
import javax.naming.ServiceUnavailableException;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import org.springframework.stereotype.Component;

/**
 * Consulta DNS MX con JNDI y límite de 3 segundos.
 */
@Component
public class JndiDnsMxResolver implements DnsMxResolver {

    private static final long TIMEOUT_SECONDS = 3L;
    private final ExecutorService executor = Executors.newCachedThreadPool();

    @Override
    public MxLookupResult hasMxRecords(String domain) {
        Future<MxLookupResult> future = executor.submit(() -> lookupMx(domain));
        try {
            return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException ex) {
            future.cancel(true);
            return MxLookupResult.TIMEOUT_OR_ERROR;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return MxLookupResult.TIMEOUT_OR_ERROR;
        } catch (ExecutionException ex) {
            return MxLookupResult.TIMEOUT_OR_ERROR;
        }
    }

    private MxLookupResult lookupMx(String domain) {
        Hashtable<String, String> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.dns.DnsContextFactory");
        env.put("com.sun.jndi.dns.timeout.initial", "1500");
        env.put("com.sun.jndi.dns.timeout.retries", "1");
        DirContext context = null;
        try {
            context = new InitialDirContext(env);
            Attributes attrs = context.getAttributes(domain, new String[] {"MX"});
            Attribute mx = attrs.get("MX");
            return (mx != null && mx.size() > 0) ? MxLookupResult.VALID : MxLookupResult.NO_MX;
        } catch (NameNotFoundException ex) {
            return MxLookupResult.NO_MX;
        } catch (CommunicationException | ServiceUnavailableException ex) {
            return MxLookupResult.TIMEOUT_OR_ERROR;
        } catch (NamingException ex) {
            return MxLookupResult.TIMEOUT_OR_ERROR;
        } finally {
            if (context != null) {
                try {
                    context.close();
                } catch (NamingException ignored) {
                }
            }
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
