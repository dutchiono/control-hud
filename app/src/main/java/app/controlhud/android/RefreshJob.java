package app.controlhud.android;

import android.app.job.*;
import android.content.*;
import android.os.Handler;
import android.os.Looper;
import android.util.SparseArray;
import org.json.JSONObject;
import java.util.concurrent.*;

public final class RefreshJob extends JobService {
 private static final int ID=1703, PERIODIC=1704;
 private static final long MIN_INTERVAL=15*60*1000L;
 private static final ExecutorService WORK=Executors.newSingleThreadExecutor();
 static final String DONE="app.controlhud.android.CHECKED";
 private final SparseArray<Run> pending=new SparseArray<>();
 private static final class Run {Future<?> task;}
 private final Handler main=new Handler(Looper.getMainLooper());
 static void configure(Context c){ensurePeriodic(c);request(c,true);}
 static void ensurePeriodic(Context c){
  JobScheduler j=c.getSystemService(JobScheduler.class);
  if(j.getPendingJob(PERIODIC)==null)j.schedule(new JobInfo.Builder(PERIODIC,new ComponentName(c,RefreshJob.class))
   .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPeriodic(MIN_INTERVAL).setPersisted(true).build());
 }
 static void request(Context c,boolean force) {
  JobScheduler j=c.getSystemService(JobScheduler.class);
  if(j.getPendingJob(ID)!=null)return;
  JSONObject watch=Data.snapshot(c);long last=watch.optLong("checked");
  if(!force&&System.currentTimeMillis()-last<MIN_INTERVAL&&Sites.covers(watch,Data.effectiveConfig(c)))return;
  j.schedule(new JobInfo.Builder(ID,new ComponentName(c,RefreshJob.class)).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build());
 }
 @Override public boolean onStartJob(JobParameters p) {
  Run run=new Run();
  run.task=WORK.submit(()->{
   String note="";
   try{
    CodexPairing.refreshMeters(this);
    Feed.fetchTasks(this);
    if(Thread.currentThread().isInterrupted())return null;

    if(Thread.currentThread().isInterrupted())return null;
    ControlWidget.render(this);
    JSONObject cfg=Data.effectiveConfig(this),next=Data.refresh(cfg);
    if(!Thread.currentThread().isInterrupted()&&cfg.toString().equals(Data.effectiveConfig(this).toString())){
     IncidentTimeline.track(Data.snapshot(this),next);
     Data.prefs(this).edit().putString("snapshot",next.toString()).apply();ControlWidget.render(this);
    }
   }catch(Exception e){note="Refresh interrupted; showing the previous check.";}
   final String result=note;
   main.post(()->{
    if(pending.get(p.getJobId())!=run)return;
    pending.remove(p.getJobId());
    sendBroadcast(new Intent(DONE).setPackage(getPackageName()).putExtra("note",result));jobFinished(p,false);
   });
   return null;
  });
  pending.put(p.getJobId(),run);
  return true;
 }
 @Override public boolean onStopJob(JobParameters p){
  Run work=pending.get(p.getJobId());pending.remove(p.getJobId());
  if(work!=null)work.task.cancel(true);
  return true;
 }
}
