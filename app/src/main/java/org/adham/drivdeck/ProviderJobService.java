package org.adham.drivdeck;

import android.app.job.JobParameters;
import android.app.job.JobService;

public final class ProviderJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        Thread worker = new Thread(() -> {
            try {
                ProviderMaintenance.runBlocking(getApplicationContext());
            } finally {
                jobFinished(params, false);
            }
        }, "ProviderMaintenance");
        worker.start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return true;
    }
}
