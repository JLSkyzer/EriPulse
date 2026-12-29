package fr.eri.eripulse.instrument;

import java.lang.instrument.*;
import java.security.ProtectionDomain;
import org.objectweb.asm.*;
import org.objectweb.asm.tree.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

/** Opt-in launch-time instrumentation; observes final classfile bytes delivered to the JVM.
 * Does not load target classes or require retransformation or module-access overrides. */
public final class MixinTimingAgent implements ClassFileTransformer {
    private static final String MERGED="Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;",BRIDGE="fr/eri/eripulse/instrument/MixinBridge";
    private static final AtomicLong seen=new AtomicLong(),transformed=new AtomicLong(),methods=new AtomicLong(),failures=new AtomicLong(),eventBusInstrumented=new AtomicLong(),eventBusSkipped=new AtomicLong();
    public static void premain(String args,Instrumentation inst){inst.addTransformer(new MixinTimingAgent(),false);}
    public static Map<String,Long> coverage(){return Map.of("candidateClasses",seen.get(),"transformedClasses",transformed.get(),"instrumentedMethods",methods.get(),"transformFailures",failures.get(),"eventBusInstrumented",eventBusInstrumented.get(),"eventBusSkipped",eventBusSkipped.get());}
    @Override public byte[] transform(Module module,ClassLoader loader,String name,Class<?> redefined,ProtectionDomain domain,byte[] buf){
        if(name==null||buf==null||redefined!=null||name.startsWith("fr/eri/eripulse/instrument/")||name.startsWith("java/")||name.startsWith("jdk/")||name.startsWith("org/objectweb/asm/"))return null;
        if(name.equals("net/minecraftforge/eventbus/EventBus"))return instrumentBus(buf);
        // Cheap classfile constant-pool string prefilter; full validated annotation needed before modification.
        if(!contains(buf,MERGED.getBytes(java.nio.charset.StandardCharsets.US_ASCII)))return null;seen.incrementAndGet();
        try{ClassNode c=new ClassNode();new ClassReader(buf).accept(c,ClassReader.EXPAND_FRAMES);int count=0;
            for(MethodNode m:c.methods){String mixin=metadata(m);if(mixin==null||!candidate(m))continue;String key=mixin+" | "+name.replace('/','.')+"#"+m.name+m.desc;if(key.length()>1024)continue;instrument(m,key);count++;}
            if(count==0)return null;ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);byte[] out=w.toByteArray();transformed.incrementAndGet();methods.addAndGet(count);return out;
        }catch(RuntimeException|LinkageError failure){failures.incrementAndGet();return null;}
    }
    private static boolean contains(byte[] bytes,byte[] needle){outer:for(int i=0;i<=bytes.length-needle.length;i++){for(int k=0;k<needle.length;k++)if(bytes[i+k]!=needle[k])continue outer;return true;}return false;}
    private static String metadata(MethodNode m){for(var list:List.of(m.visibleAnnotations==null?List.<AnnotationNode>of():m.visibleAnnotations,m.invisibleAnnotations==null?List.<AnnotationNode>of():m.invisibleAnnotations)){for(AnnotationNode a:list)if(a.desc.equals(MERGED)&&a.values!=null)for(int i=0;i+1<a.values.size();i+=2)if(a.values.get(i).equals("mixin")&&a.values.get(i+1) instanceof String s&&s.matches("[A-Za-z_$][A-Za-z0-9_$.]{0,255}"))return s;}return null;}
    private static boolean candidate(MethodNode m){return (m.access&(Opcodes.ACC_ABSTRACT|Opcodes.ACC_NATIVE))==0&&!m.name.startsWith("<")&&(m.name.startsWith("handler$")||m.name.startsWith("redirect$")||m.name.startsWith("modify$")||m.name.startsWith("args$")||m.name.startsWith("constant$")||m.name.startsWith("localvar$")||m.name.startsWith("wrapOperation$")||m.name.startsWith("wrapWithCondition$"));}
    private static int slots(List<Object> locals){int n=0;if(locals!=null)for(Object x:locals)n+=(x.equals(Opcodes.LONG)||x.equals(Opcodes.DOUBLE))?2:1;return n;}
    private static void instrument(MethodNode m,String key){
        int token=m.maxLocals,throwable=token+2;m.maxLocals+=3;
        for(AbstractInsnNode ins=m.instructions.getFirst();ins!=null;ins=ins.getNext())if(ins instanceof FrameNode f){if(f.type!=Opcodes.F_NEW)throw new IllegalStateException("unexpected frame");if(f.local==null)f.local=new ArrayList<>();int n=slots(f.local);while(n++<token)f.local.add(Opcodes.TOP);f.local.add(Opcodes.LONG);}
        LabelNode begin=new LabelNode(),end=new LabelNode(),handler=new LabelNode();InsnList prefix=new InsnList();prefix.add(new LdcInsnNode(key));prefix.add(new MethodInsnNode(Opcodes.INVOKESTATIC,BRIDGE,"enter","(Ljava/lang/String;)J",false));prefix.add(new VarInsnNode(Opcodes.LSTORE,token));prefix.add(begin);m.instructions.insert(prefix);
        for(AbstractInsnNode ins=m.instructions.getFirst();ins!=null;){AbstractInsnNode next=ins.getNext();int op=ins.getOpcode();if(op>=Opcodes.IRETURN&&op<=Opcodes.RETURN){InsnList exit=new InsnList();exit.add(new VarInsnNode(Opcodes.LLOAD,token));exit.add(new MethodInsnNode(Opcodes.INVOKESTATIC,BRIDGE,"exit","(J)V",false));m.instructions.insertBefore(ins,exit);}ins=next;}
        m.instructions.add(end);m.instructions.add(handler);Object[] locals=new Object[token+1];Arrays.fill(locals,Opcodes.TOP);locals[token]=Opcodes.LONG;m.instructions.add(new FrameNode(Opcodes.F_NEW,locals.length,locals,1,new Object[]{"java/lang/Throwable"}));m.instructions.add(new VarInsnNode(Opcodes.ASTORE,throwable));m.instructions.add(new VarInsnNode(Opcodes.LLOAD,token));m.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,BRIDGE,"exit","(J)V",false));m.instructions.add(new VarInsnNode(Opcodes.ALOAD,throwable));m.instructions.add(new InsnNode(Opcodes.ATHROW));m.tryCatchBlocks.add(new TryCatchBlockNode(begin,end,handler,null));
    }
    private static final String BUS="net/minecraftforge/eventbus/EventBus",DISPATCHER="net/minecraftforge/eventbus/api/IEventBusInvokeDispatcher",EVENT="net/minecraftforge/eventbus/api/Event",LISTENER="net/minecraftforge/eventbus/api/IEventListener";
    private static final String INVOKE_DESC="(L"+LISTENER+";L"+EVENT+";)V",HELPER_DESC="(L"+DISPATCHER+";L"+LISTENER+";L"+EVENT+";)V",HELPER="eripulse$invokeDispatcher";
    private static byte[] instrumentBus(byte[] buf){
        try{
            String hash=java.util.HexFormat.of().withUpperCase().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(buf));
            // Only the audited EventBus 6.2.33 class bytes. Unknown versions fail closed without modifying their bytecode.
            if(!hash.equals("360EDF26DBC34033E1F0A2E6CFDD3468F7C6580B167B00B1671CA4B696380303")){eventBusSkipped.incrementAndGet();return null;}
            ClassNode c=new ClassNode();new ClassReader(buf).accept(c,ClassReader.EXPAND_FRAMES);int matches=0;
            for(MethodNode m:c.methods){if(m.name.equals(HELPER)){eventBusSkipped.incrementAndGet();return null;}if(!m.name.equals("post")||!m.desc.equals("(L"+EVENT+";L"+DISPATCHER+";)Z"))continue;
                for(AbstractInsnNode ins=m.instructions.getFirst();ins!=null;){AbstractInsnNode next=ins.getNext();if(ins instanceof MethodInsnNode call&&call.getOpcode()==Opcodes.INVOKEINTERFACE&&call.owner.equals(DISPATCHER)&&call.name.equals("invoke")&&call.desc.equals(INVOKE_DESC)){m.instructions.set(call,new MethodInsnNode(Opcodes.INVOKESTATIC,BUS,HELPER,HELPER_DESC,false));matches++;}ins=next;}}
            if(matches!=1){eventBusSkipped.incrementAndGet();return null;}
            // Same operand stack and original exception range at the dispatch site; helper preserves the original throw.
            MethodNode h=new MethodNode(Opcodes.ACC_PRIVATE|Opcodes.ACC_STATIC|Opcodes.ACC_SYNTHETIC,HELPER,HELPER_DESC,null,null);InsnList x=h.instructions;LabelNode start=new LabelNode(),end=new LabelNode(),catcher=new LabelNode();x.add(new VarInsnNode(Opcodes.ALOAD,1));x.add(new VarInsnNode(Opcodes.ALOAD,2));x.add(new MethodInsnNode(Opcodes.INVOKESTATIC,BRIDGE,"enterListener","(Ljava/lang/Object;Ljava/lang/Object;)J",false));x.add(new VarInsnNode(Opcodes.LSTORE,3));x.add(start);x.add(new VarInsnNode(Opcodes.ALOAD,0));x.add(new VarInsnNode(Opcodes.ALOAD,1));x.add(new VarInsnNode(Opcodes.ALOAD,2));x.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE,DISPATCHER,"invoke",INVOKE_DESC,true));x.add(end);x.add(new VarInsnNode(Opcodes.LLOAD,3));x.add(new MethodInsnNode(Opcodes.INVOKESTATIC,BRIDGE,"exit","(J)V",false));x.add(new InsnNode(Opcodes.RETURN));x.add(catcher);x.add(new FrameNode(Opcodes.F_NEW,4,new Object[]{DISPATCHER,LISTENER,EVENT,Opcodes.LONG},1,new Object[]{"java/lang/Throwable"}));x.add(new VarInsnNode(Opcodes.ASTORE,5));x.add(new VarInsnNode(Opcodes.LLOAD,3));x.add(new MethodInsnNode(Opcodes.INVOKESTATIC,BRIDGE,"exit","(J)V",false));x.add(new VarInsnNode(Opcodes.ALOAD,5));x.add(new InsnNode(Opcodes.ATHROW));h.tryCatchBlocks.add(new TryCatchBlockNode(start,end,catcher,null));h.maxLocals=6;h.maxStack=3;c.methods.add(h);ClassWriter w=new ClassWriter(ClassWriter.COMPUTE_MAXS);c.accept(w);eventBusInstrumented.incrementAndGet();return w.toByteArray();
        }catch(Exception|LinkageError failure){failures.incrementAndGet();eventBusSkipped.incrementAndGet();return null;}
    }
}