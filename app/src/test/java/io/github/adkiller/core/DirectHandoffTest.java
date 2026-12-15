package io.github.adkiller.core;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.Test;
import static org.junit.Assert.*;

/** Deterministic executor contract regression, not an image/kernel performance measurement. */
public final class DirectHandoffTest {
    @Test public void callbacksAndDoneFuturesDoNotImplyAnIdleDirectHandoffWorker() throws Exception {
        CountDownLatch callbacks=new CountDownLatch(2),returning=new CountDownLatch(2),release=new CountDownLatch(1);
        ThreadPoolExecutor pool=new ThreadPoolExecutor(0,2,60,TimeUnit.SECONDS,
                new SynchronousQueue<>(),new ThreadPoolExecutor.AbortPolicy()){
            @Override protected void afterExecute(Runnable task,Throwable failure){
                super.afterExecute(task,failure);
                returning.countDown();
                try{release.await();}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}
            }
        };
        try{
            Future<?> first=pool.submit(callbacks::countDown),second=pool.submit(callbacks::countDown);
            assertTrue(callbacks.await(5,TimeUnit.SECONDS));
            first.get(5,TimeUnit.SECONDS);second.get(5,TimeUnit.SECONDS);
            assertTrue(returning.await(5,TimeUnit.SECONDS));
            assertTrue(first.isDone());assertTrue(second.isDone());assertEquals(0,pool.getQueue().size());
            AtomicBoolean extraRan=new AtomicBoolean();
            try{pool.submit(()->extraRan.set(true));fail("Returning workers do not have a queue slot");}
            catch(RejectedExecutionException expected){ /* Expected contract: no retry or inline fallback. */ }
            assertFalse(extraRan.get());assertEquals(2,pool.getPoolSize());
        }finally{
            release.countDown();pool.shutdownNow();assertTrue(pool.awaitTermination(5,TimeUnit.SECONDS));
        }
    }
}
