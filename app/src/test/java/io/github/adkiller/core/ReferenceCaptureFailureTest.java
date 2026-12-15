package io.github.adkiller.core;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Payload tests, not fake evidence of an Android Binder timeout or a changed capture deadline. */
public final class ReferenceCaptureFailureTest {
    @Test public void timeUsesOnlyTheSuppliedOriginalMillisecondSample(){
        ReferenceCaptureFailure failure=ReferenceCaptureFailure.time(121);
        assertEquals(ReferenceCaptureFailure.Reason.TIME,failure.reason);
        assertEquals(121000000L,failure.elapsedNs);
        assertNull(failure.getCause());
        assertTrue(failure instanceof IllegalArgumentException);
    }
    @Test public void inputNeverInventsADeadlineSample(){
        ReferenceCaptureFailure failure=ReferenceCaptureFailure.input();
        assertEquals(ReferenceCaptureFailure.Reason.INPUT,failure.reason);
        assertEquals(-1,failure.elapsedNs);assertNull(failure.getCause());
    }
    @Test public void conversionDoesNotOverflowOrTurnUnknownIntoZero(){
        long max=Long.MAX_VALUE/1000000L;
        assertEquals(max*1000000L,ReferenceCaptureFailure.time(max).elapsedNs);
        assertEquals(-1,ReferenceCaptureFailure.time(max+1).elapsedNs);
        assertEquals(-1,ReferenceCaptureFailure.time(Long.MAX_VALUE).elapsedNs);
        assertEquals(-1,ReferenceCaptureFailure.time(-1).elapsedNs);
        assertEquals(-1,ReferenceCaptureFailure.time(Long.MIN_VALUE).elapsedNs);
        assertEquals(0,ReferenceCaptureFailure.time(0).elapsedNs);
    }
    @Test public void declaredPayloadIsFinalEnumAndScalarOnly(){
        Set<String> names=new HashSet<>();
        for(Field field:ReferenceCaptureFailure.class.getDeclaredFields())if(!Modifier.isStatic(field.getModifiers())){
            names.add(field.getName());assertTrue(Modifier.isFinal(field.getModifiers()));
            assertTrue(field.getType()==long.class || field.getType()==ReferenceCaptureFailure.Reason.class);
        }
        assertEquals(new HashSet<>(Arrays.asList("reason","elapsedNs")),names);
        assertTrue(Modifier.isFinal(ReferenceCaptureFailure.class.getModifiers()));
    }
    @Test public void messagesAreFixedAndEarlierObservationsCannotChange(){
        ReferenceCaptureFailure first=ReferenceCaptureFailure.time(121),second=ReferenceCaptureFailure.time(999);
        assertEquals("Unsafe or incomplete reference tree",first.getMessage());
        assertEquals(first.getMessage(),ReferenceCaptureFailure.input().getMessage());
        assertEquals(first.getMessage(),second.getMessage());
        assertEquals(121000000L,first.elapsedNs);assertEquals(999000000L,second.elapsedNs);
        assertNotSame(first,second);
    }
}
