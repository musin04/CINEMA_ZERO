package es.cinemazero.core;

import java.util.HashSet;
import java.util.List;

/** Certificate identity only. Android still verifies the actual APK and its signed lineage. */
public final class UpdateTrustPolicy {
    private UpdateTrustPolicy(){}
    private static boolean valid(List<?> certificates){
        if(certificates==null||certificates.isEmpty())return false;
        for(Object certificate:certificates)if(certificate==null)return false;
        return new HashSet<>(certificates).size()==certificates.size();
    }
    public static <T> boolean compatible(List<T> current,List<T> candidate,
            boolean rotationAllowed,List<T> before,List<T> after){
        if(!valid(current)||!valid(candidate))return false;
        if(new HashSet<>(current).equals(new HashSet<>(candidate)))return true;
        if(!rotationAllowed||current.size()!=1||candidate.size()!=1||!valid(before)||!valid(after)
            ||after.size()<=before.size())return false;
        if(!current.get(0).equals(before.get(before.size()-1))
            ||!candidate.get(0).equals(after.get(after.size()-1)))return false;
        for(int i=0;i<before.size();i++)if(!before.get(i).equals(after.get(i)))return false;
        return true;
    }
}
