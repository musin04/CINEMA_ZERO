package es.cinemazero.core;

import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Single-writer, checksummed atomic checkpoint. No credentials or cookies are stored here. */
public final class RoomCheckpointStore {
    private static final int MAGIC=0x435A4350,MAX=2_000_000;
    private final File target;
    public RoomCheckpointStore(File target){this.target=java.util.Objects.requireNonNull(target);}
    private static byte[] digest(byte[] bytes){
        try{return MessageDigest.getInstance("SHA-256").digest(bytes);}
        catch(NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    public byte[] read()throws IOException{
        if(!target.exists())return null;
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(target)))){
            if(in.readInt()!=MAGIC)throw new IOException("Checkpoint inválido");
            int size=in.readInt();
            if(size<1||size>MAX)throw new IOException("Checkpoint excesivo");
            byte[] payload=new byte[size],hash=new byte[32];
            in.readFully(payload);in.readFully(hash);
            if(in.read()!=-1||!MessageDigest.isEqual(hash,digest(payload)))
                throw new IOException("Checkpoint dañado");
            return payload;
        }
    }
    public void write(byte[] payload)throws IOException{
        if(payload==null||payload.length<1||payload.length>MAX)throw new IOException("Checkpoint excesivo");
        File parent=target.getAbsoluteFile().getParentFile();
        if(!parent.isDirectory()&&!parent.mkdirs())throw new IOException("Directorio no disponible");
        Path pending=Files.createTempFile(parent.toPath(),"room-",".pending");
        try{
            try(FileOutputStream file=new FileOutputStream(pending.toFile());
                DataOutputStream out=new DataOutputStream(new BufferedOutputStream(file))){
                out.writeInt(MAGIC);out.writeInt(payload.length);out.write(payload);out.write(digest(payload));
                out.flush();file.getFD().sync();
            }
            // No non-atomic fallback: the previous confirmed file must survive.
            Files.move(pending,target.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
        }finally{
            // Cleanup is best effort; never report a failed commit after rename.
            try{Files.deleteIfExists(pending);}catch(IOException ignored){}
        }
    }
}
