package io.github.adkiller.core;

import org.json.*;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public final class PrivateDnsTest {
    private final PrivateDnsState original=new PrivateDnsState(null,null),target=PrivateDnsState.enabled("dns.example.org"),foreign=PrivateDnsState.enabled("other.example.org");
    private static final class Memory implements PrivateDnsTransaction.Backend,PrivateDnsRecovery.Remote {
        PrivateDnsState value;int writes,reads,calls,failAt=-1;boolean failAfterWrite,alwaysFail;
        Memory(PrivateDnsState value){this.value=value;}
        private void step()throws Exception{if(++calls==failAt || alwaysFail)throw new Exception("injected");}
        public PrivateDnsState read()throws Exception{reads++;step();return value;}
        public void host(String host)throws Exception{
            writes++;if(!failAfterWrite)step();value=new PrivateDnsState(value.mode,host);if(failAfterWrite)step();
        }
        public void mode(String mode)throws Exception{
            writes++;if(!failAfterWrite)step();value=new PrivateDnsState(mode,value.host);if(failAfterWrite)step();
        }
        public PrivateDnsTransaction.Result change(PrivateDnsState expected,PrivateDnsState desired){return PrivateDnsTransaction.change(this,expected,desired);}
    }
    private static final class Journal implements PrivateDnsRecovery.Journal {
        String record;boolean writable=true,clearable=true;int saves;
        public String read(){return record;}
        public boolean write(String value){saves++;if(!writable)return false;record=value;return true;}
        public boolean clear(){if(!clearable)return false;record=null;return true;}
    }
    @Test public void hostValidationRejectsUrlsIpsUnicodeAndAmbiguity(){
        for(String value:Arrays.asList("dns.example.org","a.b","xn--p1ai.example","dns-1.example.org"))assertTrue(value,PrivateDnsState.validHost(value));
        for(String value:Arrays.asList("", "localhost","DNS.example.org","1.2.3.4","https://dns.example.org","dns.example.org:853",
                "dns.example.org/","dns.example.org."," dns.example.org","dns..org","-dns.example","dns-.example","dns_example.org","例子.example","[::1]","a".repeat(64)+".org"))
            assertFalse(value,PrivateDnsState.validHost(value));
        assertFalse(PrivateDnsState.validHost(null));
    }
    @Test public void snapshotsPreserveNullEmptyAndExactOriginalValues()throws Exception{
        for(String mode:Arrays.asList(null,"off","opportunistic","hostname"))for(String host:Arrays.asList(null,"","dns.example.org")){
            PrivateDnsState state=new PrivateDnsState(mode,host);assertEquals(state,PrivateDnsState.parse(state.json().toString()));
        }
        assertNotEquals(original,new PrivateDnsState(null,""));
        for(String invalid:Arrays.asList("{}","{mode:'off'}","{mode:1,host:null}","{mode:'unknown',host:null}","{mode:'off',host:1}","{mode:'off',host:null,extra:true}")){
            try{PrivateDnsState.parse(invalid);fail(invalid);}catch(IllegalArgumentException|JSONException expected){}
        }
    }
    @Test public void compareBeforeWritingAndReadBackBothStages()throws Exception{
        Memory backend=new Memory(original);PrivateDnsTransaction.Result result=backend.change(original,target);
        assertEquals(PrivateDnsTransaction.Status.APPLIED,result.status);assertEquals(target,result.actual);assertEquals(2,backend.writes);assertEquals(3,backend.reads);
        assertEquals(PrivateDnsTransaction.Status.UNCHANGED,backend.change(target,target).status);assertEquals(2,backend.writes);
        assertEquals(PrivateDnsTransaction.Status.CONFLICT,backend.change(original,foreign).status);assertEquals(target,backend.value);assertEquals(2,backend.writes);
        assertEquals(result.status,PrivateDnsTransaction.Result.parse(result.encode()).status);
    }
    @Test public void failureAtEveryProviderStageIsNotReportedAsSuccess(){
        for(boolean after:Arrays.asList(false,true))for(int fail=1;fail<=5;fail++){
            Memory backend=new Memory(original);backend.failAt=fail;backend.failAfterWrite=after;
            PrivateDnsTransaction.Result result=backend.change(original,target);
            assertNotEquals(PrivateDnsTransaction.Status.APPLIED,result.status);
            assertEquals("failed call "+fail,original,backend.value);
            if(fail>1)assertEquals(PrivateDnsTransaction.Status.ROLLED_BACK,result.status);
        }
    }
    @Test public void unknownExternalChangesAreNeverRolledBack(){
        for(boolean throwAfter:Arrays.asList(false,true)){
            final int[] writes={0};
            PrivateDnsTransaction.Backend backend=new PrivateDnsTransaction.Backend(){
                PrivateDnsState state=original;
                public PrivateDnsState read(){return state;}
                public void host(String value)throws Exception{writes[0]++;state=foreign;if(throwAfter)throw new Exception();}
                public void mode(String value){writes[0]++;fail("Must not overwrite foreign mode");}
            };
            assertEquals(PrivateDnsTransaction.Status.CONFLICT,PrivateDnsTransaction.change(backend,original,target).status);assertEquals(1,writes[0]);
        }
    }
    @Test public void persistentFailureKeepsUncertainOutcome(){
        Memory backend=new Memory(original);backend.alwaysFail=true;
        PrivateDnsTransaction.Result result=backend.change(original,target);
        assertEquals(PrivateDnsTransaction.Status.UNCERTAIN,result.status);assertNull(result.actual);assertEquals(0,backend.writes);
    }
    @Test public void journalMustBeDurableBeforePrivilegedChange()throws Exception{
        Journal journal=new Journal();Memory backend=new Memory(original);journal.writable=false;
        try{PrivateDnsRecovery.apply(journal,backend,original,target.host);fail();}catch(IllegalStateException expected){}
        assertEquals(0,backend.writes);assertNull(journal.record);
        journal.writable=true;
        PrivateDnsRecovery.Remote checking=new PrivateDnsRecovery.Remote(){
            public PrivateDnsState read()throws Exception{return backend.read();}
            public PrivateDnsTransaction.Result change(PrivateDnsState from,PrivateDnsState to)throws Exception{
                assertEquals(original,PrivateDnsRecovery.parse(journal.record).before);return backend.change(from,to);
            }
        };
        assertEquals(PrivateDnsTransaction.Status.APPLIED,PrivateDnsRecovery.apply(journal,checking,original,target.host).status);
        assertNotNull(journal.record);assertEquals(target,backend.value);
        try{PrivateDnsRecovery.apply(journal,checking,target,foreign.host);fail();}catch(IllegalStateException expected){}
        assertEquals(2,backend.writes);
    }
    @Test public void confirmationCannotApplyAgainstAChangedDisplayedSnapshot()throws Exception{
        Journal journal=new Journal();Memory backend=new Memory(foreign);
        assertEquals(PrivateDnsTransaction.Status.CONFLICT,PrivateDnsRecovery.apply(journal,backend,original,target.host).status);
        assertNull(journal.record);assertEquals(0,backend.writes);
    }
    @Test public void transportDeathAfterWriteKeepsRecoverableJournal()throws Exception{
        Journal journal=new Journal();Memory backend=new Memory(original);
        PrivateDnsRecovery.Remote dying=new PrivateDnsRecovery.Remote(){
            public PrivateDnsState read(){return backend.value;}
            public PrivateDnsTransaction.Result change(PrivateDnsState from,PrivateDnsState to)throws Exception{
                backend.change(from,to);throw new Exception("transport died after write");
            }
        };
        try{PrivateDnsRecovery.apply(journal,dying,original,target.host);fail();}catch(Exception expected){}
        assertNotNull(journal.record);assertEquals(target,backend.value);
        assertEquals(PrivateDnsTransaction.Status.APPLIED,PrivateDnsRecovery.restore(journal,backend,target).status);
        assertEquals(original,backend.value);assertNull(journal.record);
    }
    @Test public void restoreAcceptsOnlyOwnedStatesAndRetainsConflicts()throws Exception{
        PrivateDnsRecovery saved=new PrivateDnsRecovery(original,target);
        for(PrivateDnsState owned:Arrays.asList(original,target,original.intermediate(target),target.intermediate(original))){
            Journal journal=new Journal();journal.record=saved.encode();Memory backend=new Memory(owned);
            PrivateDnsRecovery.restore(journal,backend,owned);assertEquals(original,backend.value);assertNull(journal.record);
        }
        Journal journal=new Journal();journal.record=saved.encode();Memory backend=new Memory(foreign);
        assertEquals(PrivateDnsTransaction.Status.CONFLICT,PrivateDnsRecovery.restore(journal,backend,foreign).status);
        assertNotNull(journal.record);assertEquals(0,backend.writes);
        backend.value=target;
        assertEquals(PrivateDnsTransaction.Status.CONFLICT,PrivateDnsRecovery.restore(journal,backend,original).status);assertEquals(0,backend.writes);
    }
    @Test public void failedRollbackAndRecoveryRecordCorruptionNeverClearBackup()throws Exception{
        Journal journal=new Journal();journal.record=new PrivateDnsRecovery(original,target).encode();
        Memory backend=new Memory(target);backend.alwaysFail=true;
        try{PrivateDnsRecovery.restore(journal,backend,target);fail();}catch(Exception expected){}
        assertNotNull(journal.record);
        journal.record="{version:2,before:{},target:{}}";backend.alwaysFail=false;
        try{PrivateDnsRecovery.restore(journal,backend,target);fail();}catch(IllegalArgumentException expected){}
        assertNotNull(journal.record);assertEquals(0,backend.writes);
    }
    @Test public void explicitAbandonmentDeletesOnlyTheConfirmedRecordAndNeverWritesSystem()throws Exception{
        Journal journal=new Journal();String record=new PrivateDnsRecovery(original,target).encode();journal.record=record;
        Memory backend=new Memory(foreign);
        assertFalse(PrivateDnsRecovery.forget(journal,backend,record,target));assertNotNull(journal.record);
        assertFalse(PrivateDnsRecovery.forget(journal,backend,"different",foreign));assertNotNull(journal.record);
        assertTrue(PrivateDnsRecovery.forget(journal,backend,record,foreign));assertNull(journal.record);
        assertEquals(foreign,backend.value);assertEquals(0,backend.writes);
    }
    @Test public void restoredSettingsWithFailedJournalClearRemainVisible()throws Exception{
        Journal journal=new Journal();journal.record=new PrivateDnsRecovery(original,target).encode();journal.clearable=false;
        Memory backend=new Memory(target);
        try{PrivateDnsRecovery.restore(journal,backend,target);fail();}catch(IllegalStateException expected){}
        assertEquals(original,backend.value);assertNotNull(journal.record);
        journal.clearable=true;PrivateDnsRecovery.restore(journal,backend,original);assertNull(journal.record);
    }
}
