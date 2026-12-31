import com.realtectonics.sim.*; import java.nio.file.*;
import java.util.*;
/**
 * Sea stacks (worn since format 171): planet.bin seed x z size. Islets of at most 150 blocks standing 6+ over the sea in the square
 * round x z at formats 170 and 171: top (h), columns (n), biggest drop to a neighbour (step; the sea floor counts, so one on a steep
 * undersea slope reads high), and water beside lower dry ground (spills).
 */
public class Stacks { public static void main(String[] a) throws Exception { var d=PlanetData.load(Path.of(a[0])); long seed=Long.parseLong(a[1]); int X=Integer.parseInt(a[2]),Z=Integer.parseInt(a[3]),n=Integer.parseInt(a[4]);
 for(int f:new int[]{170,171}){ d.format=f; var t=new Terrain(d,seed,1,1,2); int no=Terrain.Column.NO_WATER; var c=t.relaxedColumns(X-n/2,Z-n/2,n,n); boolean[] seen=new boolean[n*n]; int cnt=0,sheer=0,tall=0; long sp=0; var ex=new ArrayList<String>();
  for(int i=0;i<n*n;i++){ int x=i%n,z=i/n; if(x>0&&z>0&&x<n-1&&z<n-1&&c[i].water()!=no) for(int e:new int[]{1,-1,n,-n}) if(c[i+e].water()==no&&c[i+e].ground()<c[i].water()) sp++;
   if(seen[i]||c[i].water()!=no||c[i].ground()<62) continue; var q=new ArrayDeque<Integer>(); q.add(i); seen[i]=true; int m=0,hi=0,step=0; long sx=0,sz=0; boolean edge=false;
   while(!q.isEmpty()){int j=q.poll(); m++; hi=Math.max(hi,c[j].ground()); int jx=j%n,jz=j/n; sx+=jx; sz+=jz; if(jx==0||jz==0||jx==n-1||jz==n-1){edge=true;continue;} for(int e:new int[]{1,-1,n,-n}){int k=j+e; step=Math.max(step,c[j].ground()-c[k].ground()); if(!seen[k]&&c[k].water()==no&&c[k].ground()>=62){seen[k]=true;q.add(k);}}}
   if(!edge&&m<=150&&hi>=68){cnt++; if(step>=15)sheer++; tall=Math.max(tall,hi); ex.add((X-n/2+sx/m)+" "+(Z-n/2+sz/m)+" h"+hi+" n"+m+" step"+step);} }
  System.out.println("fmt "+f+": stacks "+cnt+", with a wall of 15+: "+sheer+", tallest y "+tall+", spills "+sp+"  "+ex.subList(0,Math.min(12,ex.size()))); } System.exit(0);} }
