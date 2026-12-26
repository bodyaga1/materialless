package app.exteraless.onboarding;

/** Production UI methods from MateriallessOnboardingActivity, with only view and platform fakes. */
public class WaitingInstallerUxFixture extends SetupBase {
    private static final int WELCOME=0, APPEARANCE=1, MIGRATE=2, READY=3, PAGE_COUNT=4;
    private boolean fromSettings=true, directMigration, pickerOpen, pickerAwaiting, pickerNeedsRetry, completing, isFinished, isPaused;
    private int currentAccount=0, cloudSetupAccount=-1;
    private UserConfig.AccountSession cloudSetupSession;
    WaitingInstallerUxFixture(){activity.onPick=()->picks++;onFragmentCreate();}
    private boolean appearanceCommitAttempted, appearanceCommitPartial, appearanceCommitRestart, draftChanges;
    private OnboardingPersonalization.Draft draft;
    private OnboardingPersonalization personalization;
    private void ensurePersonalization(Activity activity){if(personalization==null)personalization=new OnboardingPersonalization();}
    private int page=MIGRATE, reviewEditPage=-1, reviewOrigin=MIGRATE;
    private OnboardingPickerOrigin pickerOrigin;
    private boolean displayedChoosePlugins;
    private String displayedStopImportId;
    private Activity displayedPickerActivity;
    private int displayedPickerAccount=-1;
    private UserConfig.AccountSession displayedPickerSession;
    private ImportTransitionConsent activeTransitionConsent;
    private int imported, skipped, failed, seenImported, seenSkipped, seenFailed, latestNotAttempted;
    private boolean importBusy, importStopping, importInterrupted, importCanceled;
    private String importId;
    private OnboardingImportSession.State importPhase;
    private final Activity activity = new LaunchActivity();
    private final INavigationLayout nav = new INavigationLayout(){};
    private final View fragmentView = new View();
    private View body = new View();
    private final ExpressiveStyle colors = new ExpressiveStyle();
    private final View back=new View(), rail=new View(), entryUtilities=new View();
    private final View[] progress={new View(),new View(),new View(),new View()};
    private final TextView primary=new TextView(), classicIntro=new TextView(), stepLabel=new TextView(),
            bringPlugins=new TextView(), cloudSettings=new TextView(), skip=new TextView(), exitHint=new TextView();
    private TextView picker=new TextView(), importStatus=new TextView(), appearanceImport;
    private int picks, stops, completions, closes, recovers;
    private boolean lastSkip,lastClassic,lastCloud;
    private AlertDialog shownDialog;
    final Activity getParentActivity() { return activity; }
    private INavigationLayout getParentLayout() { return nav; }
    private boolean isLastFragment(){return true;}
    private boolean isRemovingFromStack(){return false;}
    private boolean isPaused(){return isPaused;}
    private AlertDialog getVisibleDialog(){return shownDialog!=null&&shownDialog.isShowing()?shownDialog:null;}
    private Object getResourceProvider() { return null; }
    private boolean hasDraftChanges() { return draftChanges; }
    private void setProminent(TextView view,boolean prominent) { view.prominent=prominent; }
    // Synthetic UI has no adaptive viewport/jump control; actual helper behavior
    // is exercised in the real scroll/shortcut geometry fixture.
    private void updateJumpToActionsEnabled() {}
    private void renderPage(boolean animate) {
        activeTransitionConsent=null;
        picker=page==MIGRATE?new TextView():null;
        importStatus=page==MIGRATE||page==READY&&hasImportReceipt()?new TextView():null;
        appearanceImport=page==APPEARANCE&&reviewEditPage!=APPEARANCE?new TextView():null;
        if(importStatus!=null)importStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        updateChrome();
    }
    // The test runner extracts real consent admission and appearance outcome
    // processing. Only heavy post-apply navigation and controller IO are faked.
    private void recordCompletion(boolean skipSetup,boolean classic,boolean cloud){lastSkip=skipSetup;lastClassic=classic;lastCloud=cloud;completions++;completing=false;}
    private AlertDialog showDialog(AlertDialog dialog) { return showDialog(dialog,null); }
    private AlertDialog showDialog(AlertDialog dialog,AlertDialog.DismissListener dismiss) { if(shownDialog!=null&&shownDialog.isShowing())shownDialog.dismiss();dialog.dismiss=dismiss;dialog.showing=true;return shownDialog=dialog; }
    private void closeSettings(boolean changed){closes++;}
    private void recoverCompletion(){recovers++;}
    private static String getString(String value){return value;}
    private static String formatString(String value,Object... args){return String.format(java.util.Locale.US,value,args);}
    // PRODUCTION MEMBERS

    private static void check(boolean value,String reason) { if(!value)throw new AssertionError(reason); }
    private static OnboardingImportSession.Snapshot snapshot(String id,OnboardingImportSession.State state,int imported,int skipped,int failed) {
        return new OnboardingImportSession.Snapshot(id,state,imported,skipped,failed);
    }
    private static void publish(OnboardingImportSession.Snapshot snapshot){OnboardingPluginImport.current=snapshot;OnboardingPluginImport.job=null;OnboardingPluginImport.stopCalls=OnboardingPluginImport.stopEffects=0;OnboardingPluginImport.lastStopId=null;}
    private static void publishJob(OnboardingImportSession job){publish(job.snapshot());OnboardingPluginImport.job=job;}
    private static void normalThenWaitingThenLateResult(){
        WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();
        OnboardingImportSession job=new OnboardingImportSession("migration-A");job.staged(0,3);int ticket=job.claimNext();
        publish(job.snapshot());host.refreshImport();
        check(host.importBusy&&!host.importStopping&&host.picker.enabled,"normal installer remains stoppable");
        check(host.picker.text.equals(R.string.OBStopRemainingImport),"normal stop button");
        check(AndroidUtilities.delay==400,"normal poll cadence");
        check(job.waitForInstaller(ticket),"admitted file transitions to delayed result");
        publish(job.snapshot());AndroidUtilities.tick();
        check(host.importBusy&&host.importStopping&&!host.importInterrupted&&!host.importCanceled,"waiting is nonterminal stop, not failure");
        check(!host.picker.enabled&&host.picker.text.equals(R.string.OBWaitingForInstaller),"waiting picker disabled with exact label");
        check(host.primary.enabled&&host.primary.text.equals(R.string.OBContinueWithoutWaiting),"continue without waiting remains available");
        check(host.exitHint.text.equals(R.string.OBWaitingInstallerExitHint),"text tells user no new import pending");
        check(host.importStatus.text.startsWith(R.string.OBWaitingForInstallerResult),"unknown result shown, not stopped terminal");
        check(host.importStatus.text.contains(formatString(R.string.OBKnownImportReceipt,0,0,0)),"zero known counts shown without invented failure");
        check(AndroidUtilities.delay==1500,"slow poll while waiting");
        check(host.exitHint.liveRegion==View.ACCESSIBILITY_LIVE_REGION_NONE,"detailed status avoids duplicate announcements");
        int updates=host.importStatus.textChanges;AndroidUtilities.tick();
        check(host.importStatus.textChanges==updates,"unchanged waiting not reannounced");
        host.pickPlugins();check(host.picks==0,"real picker entry blocked pending result");
        host.nextPage();check(host.page==READY&&host.shownDialog==null,"continue enters review without another false stop prompt");
        check(host.importStatus.text.startsWith(R.string.OBWaitingForInstallerResult),"review shows same pending result");
        host.nextPage();check(host.completions==1,"review can proceed without awaiting installer");
        check(job.record(ticket,true,false)&&job.finish(),"actual late result settles session");
        publish(job.snapshot());AndroidUtilities.tick();
        check(!host.importBusy&&host.importCanceled&&host.imported==1&&host.failed==0,"late callback settles counts exactly once");
        check(host.importStatus.text.startsWith(R.string.OBRemainingTransferStoppedAddedPlugins),"terminal canceled only after actual callback");
        check(AndroidUtilities.scheduled==null,"no polling terminal result");
        host.page=MIGRATE;host.renderPage(false);host.pickPlugins();check(host.picks==1,"new file choice enabled after terminal result");
        host.syncImport();check(host.imported==1,"repeated sync does not recount actual callback");
    }
    private static void engineUnavailableReceipt(){
        OnboardingImportSession job=new OnboardingImportSession("engine-unavailable-zero");job.staged(0,4);int ticket=job.claimNext();
        check(job.record(ticket,false,false,true),"confirmed engine startup receipt accepted");
        WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();publish(job.snapshot());host.refreshImport();
        check(host.importBusy&&host.importStopping&&!host.picker.enabled,"known engine receipt cannot unlock picker before cleanup");
        check(host.latestNotAttempted==4&&host.failed==0,"four staged files not attempted and zero file failures");
        check(host.importStatus.text.contains(formatString(R.string.OBImportNotAttempted,4)),"known not-attempted count is honest even during settlement");
        check(job.finish(),"worker can mark actual terminal engine result");
        OnboardingImportSession.Snapshot terminal=job.snapshot();
        // The import manager masks terminal state as FINALIZING until cleanup and journal publication finish.
        publish(new OnboardingImportSession.Snapshot(terminal.id,OnboardingImportSession.State.FINALIZING,
                terminal.imported,terminal.skipped,terminal.failed,terminal.notAttempted));AndroidUtilities.tick();
        check(host.importBusy&&!host.picker.enabled&&host.picker.text.equals(R.string.OBFinishing),"cleanup phase remains busy despite known engine result");
        host.pickPlugins();check(host.picks==0,"retry cannot admit a second import while cleanup owns gate");
        publish(terminal);AndroidUtilities.tick();
        check(!host.importBusy&&!host.importCanceled&&!host.importInterrupted&&host.importPhase==OnboardingImportSession.State.ENGINE_UNAVAILABLE,"engine unavailable is distinct terminal result, not canceled or interrupted");
        check(host.importStatus.text.startsWith(R.string.OBImportEngineUnavailable),"global engine explanation not generic format failure");
        check(host.importStatus.text.contains(formatString(R.string.OBKnownImportReceipt,0,0,0))&&host.importStatus.text.contains(formatString(R.string.OBImportNotAttempted,4)),"zero known counts plus exact unattempted files");
        check(host.picker.enabled&&host.picker.prominent&&host.picker.text.equals(R.string.OBChooseFilesAgain),"safe explicit file retry prominent after cleanup");
        check(host.primary.enabled&&host.primary.text.equals(R.string.OBNextReview),"optional setup can continue through review");
        check(host.exitHint.visibility==View.VISIBLE&&host.exitHint.text.equals(R.string.OBImportEngineUnavailableHint),"exit hint available even without imported plugins");
        int updates=host.importStatus.textChanges;host.refreshImport();check(host.importStatus.textChanges==updates,"terminal receipt not repeatedly reannounced");
        host.nextPage();check(host.page==READY&&host.importStatus.text.startsWith(R.string.OBImportEngineUnavailable),"review preserves engine result");
        host.nextPage();check(host.completions==1,"continue setup after unavailable engine");
        // Reopened Settings retains the incomplete receipt, while historical ordinary successes stay ignored.
        WaitingInstallerUxFixture reopened=new WaitingInstallerUxFixture();reopened.page=WELCOME;reopened.renderPage(false);reopened.refreshImport();
        check(reopened.importPhase==OnboardingImportSession.State.ENGINE_UNAVAILABLE&&reopened.latestNotAttempted==4,"reopened settings recovers incomplete engine receipt");
        check(reopened.exitHint.liveRegion==View.ACCESSIBILITY_LIVE_REGION_POLITE,"welcome announces available retry/continue hint");
        reopened.page=MIGRATE;reopened.renderPage(false);reopened.pickPlugins();check(reopened.picks==1,"reopened user can explicitly reselect files");
    }
    private static void partialEngineReceiptAndRetry(){
        OnboardingImportSession job=new OnboardingImportSession("engine-partial");job.staged(2,5);
        check(job.record(job.claimNext(),true,false),"first installed disabled");
        check(job.record(job.claimNext(),false,true),"second duplicate");
        check(job.record(job.claimNext(),false,false),"third ordinary plugin failure");
        check(job.record(job.claimNext(),false,false,true),"fourth engine startup unavailable");
        // Process death after a real engine receipt but before cleanup is interrupted, not engine terminal.
        publish(job.snapshot().afterProcessDeath());WaitingInstallerUxFixture recovered=new WaitingInstallerUxFixture();recovered.refreshImport();
        check(recovered.importInterrupted&&recovered.picker.enabled,"interrupted known receipt permits safe restart retry");
        check(recovered.importStatus.text.startsWith(R.string.OBImportWasInterruptedTheResult)&&recovered.importStatus.text.contains(formatString(R.string.OBImportNotAttempted,2)),"interrupted receipt preserves known unattempted count");
        check(job.finish(),"engine receipt settles terminal");publish(job.snapshot());WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.refreshImport();
        check(host.imported==1&&host.skipped==1&&host.failed==3&&host.latestNotAttempted==2,"actual mixed file outcomes and two remaining candidates exact");
        check(host.importStatus.text.startsWith(R.string.OBImportEngineUnavailable)&&host.picker.prominent,"engine cause takes precedence over generic per-file failures even after some success");
        check(host.importStatus.text.contains(formatString(R.string.OBKnownImportReceipt,1,1,3)),"known totals before retry unchanged");
        OnboardingImportSession retry=new OnboardingImportSession("retry-success");retry.staged(0,1);check(retry.record(retry.claimNext(),true,false)&&retry.finish(),"later explicit retry works");
        publish(retry.snapshot());host.refreshImport();
        check(host.imported==2&&host.skipped==1&&host.failed==3&&host.latestNotAttempted==0,"unattempted count is latest-only, never merged into cumulative failures");
        check(host.importStatus.text.startsWith(R.string.OBImportAdded)&&!host.importStatus.text.contains(formatString(R.string.OBImportNotAttempted,2)),"later success no stale engine-unavailable receipt");
        OnboardingImportSession ordinary=new OnboardingImportSession("ordinary-failure");ordinary.staged(0,2);check(ordinary.record(ordinary.claimNext(),false,false),"ordinary file error remains per-file");check(ordinary.record(ordinary.claimNext(),true,false)&&ordinary.finish(),"remaining ordinary file still attempted");
        publish(ordinary.snapshot());host.refreshImport();check(host.importStatus.text.startsWith(R.string.OBSomeItemsCouldNotBe)&&host.latestNotAttempted==0,"ordinary invalid plugin status unchanged");
    }
    private static void recreationAndAccessibility(){
        OnboardingImportSession.Snapshot pending=snapshot("recover",OnboardingImportSession.State.WAITING_INSTALLER,1,1,0);
        publish(pending);
        WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.page=WELCOME;host.renderPage(false);host.refreshImport();
        check(host.importBusy&&host.bringPlugins.text.equals(R.string.OBViewImport),"settings reopen attaches active pending receipt");
        check(host.exitHint.liveRegion==View.ACCESSIBILITY_LIVE_REGION_POLITE,"welcome announces pending hint without body status");
        host.isPaused=true;AndroidUtilities.tick();check(AndroidUtilities.scheduled==null,"paused poll does not rearm");
        host.refreshImport();check(AndroidUtilities.scheduled==null,"explicit refresh paused does not rearm");
        host.isPaused=false;host.refreshImport();check(AndroidUtilities.delay==1500,"resume refresh immediately recovers delayed phase");
        host.isFinished=true;AndroidUtilities.tick();check(AndroidUtilities.scheduled==null,"destroyed poll does not rearm");
        publish(pending.afterProcessDeath());WaitingInstallerUxFixture recovered=new WaitingInstallerUxFixture();recovered.refreshImport();
        check(recovered.importInterrupted&&!recovered.importBusy&&recovered.picker.enabled,"process restart shows interrupted and permits safe retry");
        check(recovered.picker.text.equals(R.string.OBChooseFilesAgain),"recovered user prompted to choose again");
        check(recovered.importStatus.text.startsWith(R.string.OBImportWasInterruptedTheResult),"after restart check Plugins before retry");
        check(recovered.imported==1&&recovered.skipped==1&&recovered.failed==0,"only journaled known results survive restart");
    }
    private static void restartWarning(){
        AppRestartHelper.calls=0;Toast.last=null;
        publish(snapshot("already-done",OnboardingImportSession.State.DONE,0,0,0));
        WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.showActualRestart(true,host.activity,true);
        check(!host.shownDialog.message.contains(R.string.OBRestartPendingImportWarning),"normal restart flow unchanged");
        publish(snapshot("new-pending",OnboardingImportSession.State.WAITING_INSTALLER,0,0,0));host.shownDialog.clickPositive();
        check(AppRestartHelper.calls==0&&host.closes==1&&!host.appearanceCommitRestart&&Toast.last.equals(R.string.OBRestartDeferredImport),"new pending import cannot be killed by unwarned old restart dialog");
        host=new WaitingInstallerUxFixture();host.showActualRestart(true,host.activity,true);
        check(host.shownDialog.message.contains(R.string.OBRestartPendingImportWarning),"pending restart explicitly warns incomplete result");
        host.shownDialog.clickNegative();check(AppRestartHelper.calls==0&&host.closes==1,"Later leaves setup without waiting");
        host=new WaitingInstallerUxFixture();host.showActualRestart(true,host.activity,true);host.shownDialog.clickPositive();
        check(AppRestartHelper.calls==1,"explicit warned user restart is allowed");
        host=new WaitingInstallerUxFixture();host.showActualRestart(true,host.activity,true);
        publish(snapshot("different-pending",OnboardingImportSession.State.WAITING_INSTALLER,0,0,0));host.shownDialog.clickPositive();
        check(AppRestartHelper.calls==1&&host.closes==1,"warning for prior job cannot approve different pending job");
    }
    private static void cloudExitWarning(){
        publish(snapshot("cloud-pending",OnboardingImportSession.State.WAITING_INSTALLER,0,0,0));
        WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.page=WELCOME;host.requestCloudSettings();
        check(host.shownDialog.message.contains(R.string.OBWaitingForInstallerResult)&&host.shownDialog.message.contains(R.string.OBCloudPendingImportWarning),"cloud tools warn about pending plugin result even without appearance draft");
        check(!host.shownDialog.message.contains(R.string.OBCloudDraftRestart),"no unrelated draft warning");
        UserConfig.AccountSession prior=UserConfig.session;UserConfig.session=new UserConfig.AccountSession(0);
        try{
            host=new WaitingInstallerUxFixture();host.fromSettings=false;host.page=WELCOME;host.requestCloudSettings();
            check(host.shownDialog.message.contains(R.string.OBCloudPendingImportWarning),"genuine inactive first launch cloud route warns too");
        }finally{UserConfig.session=prior;}
        publish(snapshot("complete",OnboardingImportSession.State.CANCELED,1,0,0));
        host=new WaitingInstallerUxFixture();host.page=WELCOME;host.requestCloudSettings();
        check(!host.shownDialog.message.contains(R.string.OBCloudPendingImportWarning),"no pending warning after terminal result");
    }
    private static void settingsCloudSession(){
        publish(null);LaunchActivity.opens=0;
        WaitingInstallerUxFixture stale=new WaitingInstallerUxFixture();stale.page=WELCOME;UserConfig.relogin();stale.requestCloudSettings();
        check(stale.shownDialog==null,"old settings wizard cannot open a cloud action after same UID relogin");
        WaitingInstallerUxFixture oldConfirm=new WaitingInstallerUxFixture();oldConfirm.page=WELCOME;oldConfirm.requestCloudSettings();
        UserConfig.relogin();oldConfirm.shownDialog.clickPositive();check(LaunchActivity.opens==0,"stale settings cloud confirmation cannot open new session");
        WaitingInstallerUxFixture queued=new WaitingInstallerUxFixture();queued.page=WELCOME;queued.requestCloudSettings();AndroidUtilities.deferImmediate=true;
        queued.shownDialog.clickPositive();UserConfig.relogin();AndroidUtilities.drainImmediate();AndroidUtilities.deferImmediate=false;
        check(LaunchActivity.opens==0,"same UID reset after confirmation but before posted cloud handoff is rejected");
        WaitingInstallerUxFixture fresh=new WaitingInstallerUxFixture();fresh.page=WELCOME;UserConfig.refreshProfile();fresh.requestCloudSettings();fresh.shownDialog.clickPositive();
        check(LaunchActivity.opens==1,"same session profile update preserves settings cloud handoff");
        UserConfig.AccountSession prior=UserConfig.session;UserConfig.session=new UserConfig.AccountSession(0);
        try{
            WaitingInstallerUxFixture initial=new WaitingInstallerUxFixture();initial.fromSettings=false;initial.page=WELCOME;initial.requestCloudSettings();initial.shownDialog.clickPositive();
            check(initial.completions==1&&initial.lastSkip&&initial.lastCloud&&!initial.lastClassic,"genuine inactive first-run cloud capability does not require an authenticated session token");
        }finally{UserConfig.session=prior;}
    }
    private static void sameBatchConsentContinue(){
        OnboardingImportSession job=new OnboardingImportSession("normal-continue");job.staged(0,2);int ticket=job.claimNext();
        publishJob(job);WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.refreshImport();host.nextPage();
        check(host.shownDialog!=null&&host.shownDialog.message.contains(R.string.OBTheCurrentFileMayFinish),"live batch confirmation explains current admitted file");
        check(host.page==MIGRATE&&OnboardingPluginImport.stopCalls==0,"opening confirmation is not permission to stop");
        // A negative/dismiss action must remain non-mutating and permit the user to confirm later.
        host.shownDialog.clickNegative();
        check(host.page==MIGRATE&&OnboardingPluginImport.stopCalls==0,"Stay leaves the current batch running");
        host.nextPage();host.shownDialog.clickPositive();
        check(host.page==READY&&host.importBusy&&host.importStopping,"approved same batch stops remaining files and enters review");
        check(OnboardingPluginImport.stopCalls==1&&"normal-continue".equals(OnboardingPluginImport.lastStopId),"one exact consented batch stop");
        check(host.imported==0&&host.failed==0&&host.skipped==0,"awaiting file result does not invent receipt counts");
        host.nextPage();check(host.completions==1&&!host.lastSkip&&!host.lastClassic&&!host.lastCloud,"ordinary review completion applies setup rather than skip/intro/cloud");
        check(OnboardingPluginImport.stopCalls==1,"already-stopping review does not stop again");
        check(job.record(ticket,true,false)&&job.finish(),"same admitted file settles naturally after stop remaining");
        OnboardingPluginImport.current=job.snapshot();host.syncImport();host.syncImport();
        check(host.imported==1&&host.failed==0&&!host.importBusy,"actual same-batch late confirmation counted once");
    }
    private static void sameBatchTerminalBeforeConfirm(){
        OnboardingImportSession job=new OnboardingImportSession("normal-terminal");job.staged(0,1);int ticket=job.claimNext();
        publishJob(job);WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.refreshImport();host.nextPage();
        check(host.shownDialog!=null,"ordinary active import requires confirmation");
        check(job.record(ticket,true,false)&&job.finish(),"approved original batch finishes normally while dialog is open");
        OnboardingPluginImport.current=job.snapshot();host.shownDialog.clickPositive();
        check(host.page==READY&&!host.importBusy&&host.imported==1,"same already-finished batch can proceed with actual result");
        check(OnboardingPluginImport.stopCalls==0,"same terminal original batch needs no stop call");
    }
    private static void ordinaryExitAndLogin(){
        publish(null);
        WaitingInstallerUxFixture settings=new WaitingInstallerUxFixture();settings.page=APPEARANCE;settings.draftChanges=true;
        settings.requestExit(false);
        check(settings.shownDialog!=null&&settings.shownDialog.message.contains(R.string.OBYourAppearanceChangesWonT),"unsaved appearance exit retains discard warning");
        check(!settings.shownDialog.message.contains(R.string.OBWeLlStopRemainingImports),"no invented import warning for draft-only exit");
        check(OnboardingPluginImport.stopCalls==0&&settings.completions==0,"draft confirmation must not close or stop until approved");
        settings.shownDialog.clickPositive();
        check(settings.completions==1&&settings.lastSkip&&!settings.lastClassic&&!settings.lastCloud,"draft-only Settings exit chooses discard, not apply or login cloud");
        check(OnboardingPluginImport.stopCalls==0,"draft-only approved exit cannot request stop");

        // Ordinary first-run has a real inactive AccountSession (UID zero),
        // rather than the positive-UID default used by Settings controls.
        UserConfig.AccountSession saved=UserConfig.session;UserConfig.session=new UserConfig.AccountSession(0);
        try{
            WaitingInstallerUxFixture login=new WaitingInstallerUxFixture();login.fromSettings=false;login.page=WELCOME;
            login.requestExit(false);check(login.shownDialog==null&&login.completions==1&&login.lastSkip&&!login.lastClassic&&!login.lastCloud,"unchanged first-run no-draft route signs in directly");
            WaitingInstallerUxFixture intro=new WaitingInstallerUxFixture();intro.fromSettings=false;intro.page=WELCOME;
            intro.requestExit(true);check(intro.shownDialog==null&&intro.completions==1&&intro.lastSkip&&intro.lastClassic&&!intro.lastCloud,"explicit classic intro remains alternate default-login route");
            check(OnboardingPluginImport.stopCalls==0,"no-job login/intro route never stops an import");
        }finally{UserConfig.session=saved;}
    }
    private static void waitingExitAndCloud(){
        OnboardingImportSession job=new OnboardingImportSession("normal-waiting-exit");job.staged(0,2);int ticket=job.claimNext();
        check(job.waitForInstaller(ticket),"known installer pending state");publishJob(job);
        WaitingInstallerUxFixture leave=new WaitingInstallerUxFixture();leave.page=MIGRATE;leave.refreshImport();leave.requestExit(false);
        check(leave.shownDialog!=null&&leave.shownDialog.message.contains(R.string.OBWaitingForInstallerResult),"leave while installer pending warns honest unknown outcome");
        leave.shownDialog.clickPositive();
        check(leave.completions==1&&leave.lastSkip,"warned pending same batch can leave without waiting");
        check(OnboardingPluginImport.stopCalls==0&&OnboardingPluginImport.stopEffects==0&&job.snapshot().state==OnboardingImportSession.State.WAITING_INSTALLER,"waiting callback not stopped again or resolved by exit consent");
        publishJob(job);LaunchActivity.opens=0;
        WaitingInstallerUxFixture cloud=new WaitingInstallerUxFixture();cloud.page=WELCOME;cloud.draftChanges=true;cloud.refreshImport();cloud.requestCloudSettings();
        check(cloud.shownDialog.message.contains(R.string.OBCloudDraftRestart)&&cloud.shownDialog.message.contains(R.string.OBCloudPendingImportWarning),"cloud handoff warns staged draft and real pending importer");
        cloud.shownDialog.clickPositive();
        check(LaunchActivity.opens==1&&cloud.completions==0&&cloud.draftChanges,"settings cloud handoff retains original wizard/draft rather than completing setup");
        check(OnboardingPluginImport.stopCalls==0&&OnboardingPluginImport.stopEffects==0&&job.snapshot().state==OnboardingImportSession.State.WAITING_INSTALLER,"same warned WAITING cloud route never stops again or fabricates terminal result");
        check(job.record(ticket,false,true)&&job.finish(),"real duplicate receipt settles later");OnboardingPluginImport.current=job.snapshot();cloud.syncImport();cloud.syncImport();
        check(cloud.skipped==1&&cloud.failed==0&&!cloud.importBusy,"late real duplicate receipt counts exactly once after cloud handoff");
    }
    private static void actualRenderedPickerControl(){
        OnboardingImportSession job=new OnboardingImportSession("normal-rendered-stop");job.staged(0,2);int ticket=job.claimNext();publishJob(job);
        WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.refreshImport();
        check(host.picker.text.equals(R.string.OBStopRemainingImport),"actual rendered migration control labels current stop");
        host.onPickerAction(host.picker);
        check(OnboardingPluginImport.stopCalls==1&&"normal-rendered-stop".equals(OnboardingPluginImport.lastStopId),"direct rendered stop authorizes one matching batch only");
        check(host.page==MIGRATE&&host.importBusy&&host.importStopping&&!host.picker.enabled,"direct stop remains on migration pending receipt with disabled picker");
        check(job.record(ticket,true,false)&&job.finish(),"directly stopped batch's admitted file settles naturally");OnboardingPluginImport.current=job.snapshot();host.refreshImport();
        check(host.picker.enabled&&host.imported==1&&!host.importBusy,"actual final direct-stop receipt enables file picker again");
        host.onPickerAction(host.picker);check(host.picks==1&&OnboardingPluginImport.stopCalls==1,"rendered choose action starts explicit new selection without another stop");
    }
    private static void appearanceApplyResult(){
        publish(null);Toast.last=null;AppRestartHelper.calls=0;
        WaitingInstallerUxFixture host=new WaitingInstallerUxFixture();host.page=READY;
        OnboardingPersonalization applied=new OnboardingPersonalization();applied.restart=true;host.personalization=applied;
        host.complete(false);check(applied.applies==1&&host.appearanceCommitAttempted&&!host.appearanceCommitPartial&&host.appearanceCommitRestart,"normal checked appearance save permits actual confirmed dock restart");
        check(Toast.last==null,"success does not claim incomplete save");
        // Recreated personalization field after theme rebuild, or an ordinary
        // navigation rejection, cannot replay the already attempted write.
        OnboardingPersonalization replacement=new OnboardingPersonalization();host.personalization=replacement;host.complete(false);
        check(applied.applies==1&&replacement.applies==0&&host.appearanceCommitRestart,"one-shot completion survives a replaced appearance controller");
        host.showActualRestart(host.appearanceCommitRestart,host.activity,true);check(host.shownDialog.title.equals(R.string.OBSettingsApplied),"normal verified restart dialog remains success title");host.shownDialog.clickNegative();
        check(AppRestartHelper.calls==0&&!host.appearanceCommitRestart,"verified restart remains optional, Later does not kill process");
        host=new WaitingInstallerUxFixture();host.page=READY;host.personalization=new OnboardingPersonalization();host.personalization.boolFailure=true;host.personalization.restart=false;
        host.complete(false);check(host.appearanceCommitAttempted&&host.appearanceCommitPartial&&!host.appearanceCommitRestart&&Toast.last.equals(R.string.OBAppearanceSavePartial),"checked boolean failure produces generic partial outcome, never optimistic dock restart");
        host.showActualRestart(host.appearanceCommitRestart,host.activity,true);check(host.shownDialog==null&&host.closes==1&&AppRestartHelper.calls==0,"unconfirmed settings never expose restart dialog");
        host.complete(false);check(host.personalization.applies==1,"partial outcome is also one shot");
        host=new WaitingInstallerUxFixture();host.page=READY;host.personalization=new OnboardingPersonalization();host.personalization.themeFailure=true;host.personalization.restart=false;
        host.complete(false);check(host.appearanceCommitAttempted&&host.appearanceCommitPartial&&!host.appearanceCommitRestart&&Toast.last.equals(R.string.OBAppearanceSavePartial),"checked theme failure produces generic partial outcome, never optimistic dock restart or misleading font toast");
        host.showActualRestart(host.appearanceCommitRestart,host.activity,true);check(host.shownDialog==null&&host.closes==1&&AppRestartHelper.calls==0,"unconfirmed theme never exposes hard-restart dialog");
        host.complete(false);check(host.personalization.applies==1,"theme partial outcome is also one shot");
        host=new WaitingInstallerUxFixture();host.page=READY;host.personalization=new OnboardingPersonalization();host.personalization.fontFailure=true;host.personalization.restart=true;
        host.complete(false);check(host.appearanceCommitPartial&&host.appearanceCommitRestart&&Toast.last.equals(R.string.OBCouldNotApplyTheSelected),"font-only failure retains legacy toast and independent verified boolean dock restart");
        host.showActualRestart(host.appearanceCommitRestart,host.activity,true);check(host.shownDialog.title.equals(R.string.OBSomeSettingsCouldNotBe2),"verified restart after only font failure names partial save");host.shownDialog.clickNegative();
        host=new WaitingInstallerUxFixture();host.page=READY;host.personalization=new OnboardingPersonalization();host.personalization.fontFailure=true;host.personalization.fontUnconfirmed=true;host.personalization.restart=false;
        host.complete(false);check(host.appearanceCommitAttempted&&host.appearanceCommitPartial&&!host.appearanceCommitRestart&&Toast.last.equals(R.string.OBAppearanceSavePartial),"unconfirmed font persistence produces generic partial warning, not validation-only font error or restart");
        host.showActualRestart(host.appearanceCommitRestart,host.activity,true);check(host.shownDialog==null&&host.closes==1&&AppRestartHelper.calls==0,"unconfirmed font cannot expose hard restart");
        host.complete(false);check(host.personalization.applies==1,"unconfirmed font remains one-shot across completion recovery");
        host=new WaitingInstallerUxFixture();host.page=READY;host.personalization=new OnboardingPersonalization();host.personalization.throwsError=true;host.personalization.restart=true;
        host.complete(false);check(host.appearanceCommitAttempted&&host.appearanceCommitPartial&&!host.appearanceCommitRestart&&Toast.last.equals(R.string.OBSomeSettingsCouldNotBe),"runtime failure clears unverified restart instead of optimistic preview");
        host=new WaitingInstallerUxFixture();host.page=READY;host.personalization=new OnboardingPersonalization();host.complete(true);
        check(host.personalization.applies==0&&!host.appearanceCommitAttempted&&!host.appearanceCommitPartial&&!host.appearanceCommitRestart,"discard/skip never invokes the checked appearance writer");
    }
    public static void main(String[] args){appearanceApplyResult();normalThenWaitingThenLateResult();engineUnavailableReceipt();partialEngineReceiptAndRetry();recreationAndAccessibility();restartWarning();cloudExitWarning();settingsCloudSession();sameBatchConsentContinue();sameBatchTerminalBeforeConfirm();ordinaryExitAndLogin();waitingExitAndCloud();actualRenderedPickerControl();System.out.println("Actual WAITING_INSTALLER UX, restart and cloud-session scenarios passed");}
}
class SetupBase {public boolean onFragmentCreate(){return true;}}
class OnboardingPersonalization {
    static final class Draft{}
    int applies;boolean restart,boolFailure,fontFailure,fontUnconfirmed,themeFailure,throwsError;
    boolean hasChanges(){return true;}
    boolean apply(){applies++;if(throwsError)throw new IllegalStateException("synthetic apply rejection");return restart;}
    boolean didApplyFail(){return boolFailure||fontFailure||fontUnconfirmed||themeFailure;}
    boolean didBooleanApplyFail(){return boolFailure;}
    boolean didThemeApplyFail(){return themeFailure;}
    boolean didFontApplyUnconfirmed(){return fontUnconfirmed;}
}
class Activity {Runnable onPick;boolean isFinishing(){return false;}boolean isDestroyed(){return false;}void startActivityForResult(Object intent,int code){if(onPick!=null)onPick.run();}}
interface INavigationLayout {}
class UserConfig {static final int MAX_ACCOUNT_COUNT=10;static int selectedAccount=0;static AccountSession session=new AccountSession(101);static final class AccountSession{final long userId;AccountSession(long uid){userId=uid;}}static UserConfig getInstance(int a){return new UserConfig();}static int getActivatedAccountsCount(){return session.userId>0?1:0;}AccountSession getAccountSession(){return session;}long getClientUserId(){return session.userId;}boolean matchesAccountSession(AccountSession expected){return expected!=null&&expected==session&&expected.userId>0;}static void relogin(){session=new AccountSession(101);}static void refreshProfile(){}}
class OnboardingState {static void prepareLogin(int account){}}
class Intent { Intent(Activity activity,Class<?> destination){} }
class LaunchActivity extends Activity implements OnboardingPickerOrigin.Host {static int opens;public boolean allowsOnboardingPickerResult(WaitingInstallerUxFixture owner){return true;}boolean allowsOnboardingCloudLogin(){return true;}boolean canOpenCloudSettingsFromSetup(WaitingInstallerUxFixture host){return true;}boolean openCloudSettingsFromSetup(WaitingInstallerUxFixture host){opens++;return true;}}
class AppRestartHelper {static int calls;static void triggerRebirth(Activity activity,Intent intent){calls++;}}
class FileLog {static void e(Throwable error){}static void e(String message){} }
class Toast {static final int LENGTH_SHORT=0,LENGTH_LONG=1;static String last;final String text;Toast(String text){this.text=text;}static Toast makeText(Activity activity,String text,int duration){return new Toast(text);}void show(){last=text;}}
class AndroidUtilities {static Runnable scheduled;static long delay;static boolean deferImmediate;static java.util.Queue<Runnable> immediate=new java.util.ArrayDeque<>();static void runOnUIThread(Runnable task){if(deferImmediate)immediate.add(task);else task.run();}static void drainImmediate(){while(!immediate.isEmpty())immediate.remove().run();}static void runOnUIThread(Runnable task,long wait){scheduled=task;delay=wait;}static void cancelRunOnUIThread(Runnable task){if(scheduled==task)scheduled=null;}static void tick(){Runnable task=scheduled;scheduled=null;if(task!=null)task.run();}}
class OnboardingPluginImport {
    static OnboardingImportSession.Snapshot current;static OnboardingImportSession job;static int stopCalls,stopEffects;static String lastStopId;
    static OnboardingImportSession.Snapshot latest(Activity activity){return current;}
    static void stopRemaining(Activity activity,String id){stopCalls++;lastStopId=id;if(job!=null&&id!=null&&id.equals(job.snapshot().id)&&job.stop()){stopEffects++;current=job.snapshot();}}
    static Object createPickerIntent(){return new Object();}
}
class OnboardingPickerOrigin {interface Host {boolean allowsOnboardingPickerResult(WaitingInstallerUxFixture owner);}final Activity activity;OnboardingPickerOrigin(WaitingInstallerUxFixture host){activity=host.getParentActivity();}int registerRequest(){return 27357;}Activity currentActivity(){return activity;}void releaseRequest(){}}
class ExpressiveStyle {int primary=1,outline=2;static Object shape(int tint,int width,int radius){return new Object();}}
class View {interface OnClickListener{void onClick(View view);}OnClickListener click;void setOnClickListener(OnClickListener listener){click=listener;}static final int VISIBLE=0,GONE=8,ACCESSIBILITY_LIVE_REGION_NONE=0,ACCESSIBILITY_LIVE_REGION_POLITE=1;int visibility,liveRegion;boolean enabled=true;Object tag;void setVisibility(int value){visibility=value;}void setEnabled(boolean value){enabled=value;}void setAlpha(float alpha){}Object getTag(){return tag;}void setTag(Object value){tag=value;}void setBackground(Object value){}void setAccessibilityLiveRegion(int value){liveRegion=value;}}
class TextView extends View {String text="";int textChanges;boolean prominent;CharSequence getText(){return text;}void setText(String value){text=value;textChanges++;}}
class AlertDialog {
    interface ButtonListener{void click(AlertDialog dialog,int which);}interface DismissListener{void close(Object dialog);}String title,message;ButtonListener positive,negative;DismissListener dismiss;boolean showing;
    boolean isShowing(){return showing;}
    void dismiss(){if(!showing)return;showing=false;if(dismiss!=null)dismiss.close(this);}
    private void clickButton(ButtonListener listener){if(!showing)return;boolean defer=AndroidUtilities.deferImmediate;AndroidUtilities.deferImmediate=true;try{if(listener!=null)listener.click(this,0);}finally{dismiss();AndroidUtilities.deferImmediate=defer;}if(!defer)AndroidUtilities.drainImmediate();}
    void clickPositive(){clickButton(positive);}void clickNegative(){clickButton(negative);}
    void setCanCancel(boolean value){}void setCancelable(boolean value){}void setCanceledOnTouchOutside(boolean value){}
    static class Builder {final AlertDialog dialog=new AlertDialog();Builder(Activity activity,Object provider){}Builder setTitle(String value){dialog.title=value;return this;}Builder setMessage(String value){dialog.message=value;return this;}Builder setPositiveButton(String label,ButtonListener click){dialog.positive=click;return this;}Builder setNegativeButton(String label,ButtonListener click){dialog.negative=click;return this;}AlertDialog create(){return dialog;}}
}
class R {static class string { // RESOURCE_STUBS
}}
