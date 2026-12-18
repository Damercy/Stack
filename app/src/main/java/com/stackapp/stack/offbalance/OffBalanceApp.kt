package com.stackapp.stack.offbalance
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Trace
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.testTag
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.ui.NavDisplay
import com.stackapp.stack.tap.AndroidHapticEngine
import kotlinx.coroutines.*
import kotlin.math.abs
private enum class Screen { HOME, PLAY, ONBOARDING, ACCOUNT, DIFFICULTY, TRIALS, MUSIC, SETTINGS, TODAY, RIVALS, PROFILE, COUNTRY, STYLE, REVIEW_ACCESS }
@Composable fun OffBalanceApp(context:Context, initialName:String?, initialCountry:String, saveName:(String)->Unit, saveCountry:(String)->Unit, onLanding:suspend ()->Unit, openRivalsRequest:Int=0,demoSession:DemoSession?=null) {
    val storage=demoSession?.storage ?: context
    fun openDemo(code:String){context.startActivity(Intent(context,com.stackapp.stack.DemoActivity::class.java).putExtra(ReviewerAccess.EXTRA_CODE,code))}
    val prefs=remember { BalancePreferences(storage) }
    val analytics=remember{BalanceAnalytics(context,enabled=demoSession==null)}
    val review=remember{BalanceReview(context,prefs,analytics)}
    val account=remember{demoSession?.account ?: BalanceAccountFactory.create(context)}
    val accountState by account.state.collectAsState()
    val remote=remember{BalanceRemoteConfig(storage,enabled=demoSession==null)}
    val config by (demoSession?.config ?: remote.state).collectAsState()
    val configUpdate by remote.updateRevision.collectAsState()
    val store=remember{demoSession?.pack ?: StylePackFactory.create(context)}
    val pack by store.state.collectAsState()
    var skin by remember{mutableStateOf(prefs.skin)}
    var trying by remember { mutableStateOf<BalanceSkin?>(null) }
    val activeSkin = trying ?: if(pack.owned) skin else BalanceSkin.GOLD
    val palette=activeSkin.palette
    val Sun=palette.background;val Cobalt=palette.primary;val Vermilion=palette.accent;val Ink=palette.ink;val Cream=palette.paper
    SideEffect{
        (context as? android.app.Activity)?.window?.let { window ->
            androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).apply {
                isAppearanceLightStatusBars=palette.background!=BalanceSkin.NIGHT.palette.background
                isAppearanceLightNavigationBars=isAppearanceLightStatusBars
            }
        }
    }
    val tilt=remember { BalanceTilt(context) }
    val audio=remember { BalanceAudio(context) }
    val haptic=remember { AndroidHapticEngine(context) }
    val scope=rememberCoroutineScope()
    val social=remember{demoSession?.competition ?: CompetitionFactory.create()}
    val rivals=remember{RivalStore(storage)}
    val reminders=remember{BalanceReminders(storage,active=demoSession==null)}
    var reminderOn by remember{mutableStateOf(reminders.enabled && reminders.permitted())}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->reminderOn=granted;reminders.enabled=granted}
    var own by remember{mutableStateOf<Competitor?>(null)}
    var followed by remember{mutableStateOf(rivals.ids())}
    var people by remember{mutableStateOf(emptyList<Competitor>())}
    var query by rememberSaveable{mutableStateOf("")}
    var results by remember{mutableStateOf(emptyList<Competitor>())}
    var socialError by remember{mutableStateOf("")}
    var loadingSocial by remember{mutableStateOf(false)}
    var searching by remember{mutableStateOf(false)}
    var leaders by remember{mutableStateOf(emptyList<Competitor>())}
    var leadersLoading by remember{mutableStateOf(false)}
    var leadersError by remember{mutableStateOf("")}
    var boardMode by remember { mutableStateOf(prefs.difficulty) }
    var leaderboardDay by remember{mutableStateOf(competitionDay())}
    var searchError by remember{mutableStateOf("")}
    var refresh by remember{mutableIntStateOf(0)}
    var profileBusy by remember{mutableStateOf(false)}
    var confirmDelete by remember{mutableStateOf(false)}
    var difficulty by remember { mutableStateOf(prefs.difficulty) }
    var onboardingStep by remember { mutableIntStateOf(prefs.onboardingStep) }
    var onboardingPlaying by remember { mutableStateOf(false) }
    var onboardingReplay by rememberSaveable { mutableStateOf(false) }
    var trial by remember { mutableIntStateOf(-1) }
    var trialSelected by remember { mutableIntStateOf(prefs.trialsComplete.coerceAtMost(3)) }
    var paused by remember { mutableStateOf(false) }
    var music by remember { mutableFloatStateOf(prefs.music) }
    var effects by remember { mutableFloatStateOf(prefs.effects) }
    var sensitivity by remember { mutableFloatStateOf(prefs.sensitivity) }
    var touch by remember { mutableStateOf(prefs.touch || !tilt.available) }
    var vibration by remember { mutableStateOf(prefs.haptics) }
    var track by remember { mutableIntStateOf(prefs.track) }
    var autoMusic by remember { mutableStateOf(prefs.autoMusic) }
    var preview by remember { mutableStateOf(false) }
    var displayName by rememberSaveable { mutableStateOf(initialName.orEmpty()) }
    var country by rememberSaveable { mutableStateOf(initialCountry) }
    var profileError by remember { mutableStateOf("") }
    var foreground by remember { mutableStateOf(true) }
    var score by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }
    var down by remember { mutableStateOf(false) }
    var won by remember { mutableStateOf(false) }
    val navigation=remember {
        mutableStateListOf(Screen.HOME).apply {
            when {
                onboardingReplay -> { add(Screen.SETTINGS);add(Screen.ONBOARDING) }
                !prefs.introduced -> add(if(demoSession==null)Screen.PLAY else Screen.ONBOARDING)
            }
        }
    }
    val session = remember { RunSession() }
    var previewSkin by remember { mutableStateOf<BalanceSkin?>(null) }
    var previewTrack by remember { mutableIntStateOf(3) }
    val current=navigation.last()
    LaunchedEffect(current,foreground,preview,track,pack.owned){
        if(current==Screen.MUSIC && foreground && preview && track>=3 && !pack.owned){delay(15_000);preview=false}
        if(current!=Screen.MUSIC && current!=Screen.STYLE && !pack.owned && track>=3){preview=false;track=prefs.track.coerceIn(0,2)}
    }
    LaunchedEffect(current,previewTrack,preview){
        if(current==Screen.STYLE && preview){delay(15000);preview=false}
    }
    var game by remember { mutableStateOf(BalancePhysicsFactory.create(difficulty,false,trial,0)) }
    val frozen=remember { mutableStateOf(game.snapshot().copy(previousBest=prefs.best(difficulty))) }
    LaunchedEffect(game,current){
        if(current==Screen.HOME)analytics.event("home_viewed",difficulty)
        if(current==Screen.PLAY && !started && !down && !won && !paused){
            analytics.event("board_ready",difficulty)
        }
    }
    LaunchedEffect(current,pack,config.payments,config.verificationReady){
        if(current==Screen.STYLE && config.payments && config.verificationReady && !pack.owned && !pack.pending && !pack.busy && pack.ready && pack.price.isNotBlank())
            analytics.event("store_ready",difficulty)
    }
    var runConfig by remember{mutableStateOf(config)}
    var runBest by remember{mutableIntStateOf(prefs.best(difficulty))}
    var runEnded by remember{mutableStateOf(false)}
    var newBest by remember{mutableStateOf(false)}
    var reward by remember{mutableStateOf<BalanceReward?>(null)}
    var rewardId by remember{mutableIntStateOf(0)}
    var recoveryShown by remember{mutableStateOf(false)}
    var passesLogged by remember{mutableIntStateOf(0)}

    var homeOffer by remember{mutableStateOf(false)}
    LaunchedEffect(current,foreground,pack.owned,pack.ready,config){
        if(current!=Screen.HOME){homeOffer=false;return@LaunchedEffect}
        if(!foreground || pack.owned || !config.payments || !config.verificationReady || !config.offerHome){homeOffer=false;return@LaunchedEffect}
        if(!homeOffer && config.homeOfferEligible(prefs.completedRuns,pack.owned,pack.ready,System.currentTimeMillis(),prefs.offerShownAt)){
            homeOffer=true;prefs.offerShownAt=System.currentTimeMillis();analytics.event("style_home_offer_shown",difficulty)
        }
    }
    LaunchedEffect(config.googleSignIn){account.configure(config.googleSignIn)}
    LaunchedEffect(accountState.revision,accountState.signedIn){
        if(accountState.revision>0){own=null;displayName="";saveName("");socialError="";refresh++}
        if(accountState.signedIn)refresh++
    }
    LaunchedEffect(current,down,won,foreground,reward,homeOffer,config.reviews,config.reviewMinRuns,config.reviewAgeHours){
        if(!foreground || reward!=null || homeOffer || !prefs.introduced || current!=Screen.HOME)return@LaunchedEffect
        val activity=context as? android.app.Activity ?: return@LaunchedEffect
        delay(1500)
        scope.launch {
            review.consider(activity,config,ReviewMoment(newBest,score,prefs.trialsComplete,current==Screen.HOME)){
                foreground && navigation.last()==current && reward==null && !homeOffer
            }
        }
    }
    LaunchedEffect(current,foreground,config,configUpdate,onboardingStep){if(foreground && current!=Screen.PLAY){remote.boundary();store.sync(config);reminders.sync()}}
    DisposableEffect(Unit){onDispose{remote.close();store.close();account.close()}}
    val sensorActive=foreground && (current==Screen.ONBOARDING && onboardingStep==1 || current==Screen.PLAY && !paused && !down && !won)
    val running=current==Screen.PLAY && sensorActive && started
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(openRivalsRequest){if(openRivalsRequest>0){navigation.clear();navigation.add(Screen.HOME);navigation.add(if(config.friends)Screen.RIVALS else Screen.TODAY)}}
    LaunchedEffect(current,foreground,down,refresh,followed,accountState.revision,accountState.signedIn){
        if(!config.friends || !foreground || current==Screen.PLAY && !down)return@LaunchedEffect
        if(!social.available)return@LaunchedEffect
        loadingSocial=true;socialError=""
        try {
            own=social.own()
            own?.let{player->prefs.restoreRecords(player);if(accountState.signedIn){displayName=player.username;saveName(player.username)}}
            if(own!=null){Difficulty.entries.forEach{mode->own=social.publish(mode,prefs.best(mode),prefs.today(mode))}}
            people=social.load(followed)
        } catch(cancelled:CancellationException){throw cancelled}
        catch(_:Exception){socialError="Couldn’t connect. Try again."}
        finally{loadingSocial=false}
    }
    LaunchedEffect(query,current,refresh){
        if(!config.friends || current!=Screen.RIVALS)return@LaunchedEffect
        results=emptyList();searchError="";searching=query.trim().length>=2 && social.available
        if(!searching)return@LaunchedEffect
        delay(300)
        try{results=social.search(query).filter{it.id!=own?.id}}catch(cancelled:CancellationException){throw cancelled}
        catch(_:Exception){searchError="Search unavailable. Retry."}finally{searching=false}
    }
    LaunchedEffect(current,foreground){
        if(current==Screen.TODAY && foreground)while(isActive){leaderboardDay=competitionDay();delay(30_000)}
    }
    LaunchedEffect(current,foreground,boardMode,refresh,leaderboardDay,config.friends,loadingSocial){
        leaders=emptyList();leadersError=""
        if(current!=Screen.TODAY || !foreground || !config.friends)return@LaunchedEffect
        if(loadingSocial){leadersLoading=true;return@LaunchedEffect}
        if(!social.available){leadersError="Connect to see today's leaders.";return@LaunchedEffect}
        leadersLoading=true
        try { leaders=social.leaders(boardMode) }
        catch(cancelled:CancellationException){throw cancelled}
        catch(_:Exception){leadersError="Couldn’t load today’s leaders."}
        finally{leadersLoading=false}
    }
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,event ->
            when(event){
                Lifecycle.Event.ON_RESUME -> {foreground=true;reminders.sync()}
                Lifecycle.Event.ON_PAUSE -> {foreground=false;reward=null;if(navigation.last()==Screen.PLAY && !down && !won && started && !paused){
                    analytics.runEvent("run_interrupted",session,score)
                    paused=true
                }}
                else -> Unit
            }
        };lifecycle.addObserver(observer)
        onDispose {lifecycle.removeObserver(observer);tilt.stop();audio.close()}
    }
    DisposableEffect(sensorActive,touch) {if(sensorActive && !touch)tilt.start() else tilt.stop();onDispose{tilt.stop()}}
    LaunchedEffect(track,autoMusic,difficulty,music,current,running,preview,foreground,pack.owned,onboardingPlaying,trying,previewTrack) {
        audio.update(if(trying!=null && current==Screen.PLAY || current==Screen.STYLE && preview)previewTrack else if(autoMusic && current!=Screen.MUSIC)difficulty.ordinal else if(track<3 || pack.owned || current==Screen.MUSIC && preview)track else 0,music,foreground && (running || (current==Screen.MUSIC || current==Screen.STYLE) && preview || current==Screen.ONBOARDING && onboardingPlaying))
    }
    fun go(screen:Screen){if(screen==Screen.STYLE){preview=false;previewSkin=trying ?: if(pack.owned)skin else BalanceSkin.NIGHT;if(trying==null)previewTrack=if(track>=3)track else 5;analytics.event("style_pack_view",difficulty,score)};if(screen==Screen.MUSIC && autoMusic)track=difficulty.ordinal;if(navigation.last()!=screen)navigation.add(screen)}
    fun back(){
        preview=false
        if(navigation.last()==Screen.ONBOARDING){
            if(onboardingStep>0){onboardingStep--;prefs.onboardingStep=onboardingStep}
            else {analytics.tutorial("tutorial_skip",onboardingStep,onboardingReplay);prefs.introduced=true;if(onboardingReplay && navigation.size>1){onboardingReplay=false;navigation.removeAt(navigation.lastIndex)}else {navigation.clear();navigation.add(Screen.HOME)}}
        } else if(navigation.last()==Screen.PLAY){
            if(down || won || !started && paused){trying=null;paused=false;down=false;won=false;navigation.clear();navigation.add(Screen.HOME)}
            else {paused=!paused;reward=null}
        } else if(navigation.size>1){if(navigation.last()==Screen.ACCOUNT)account.cancelSwitch();navigation.removeAt(navigation.lastIndex)}
    }
    fun start(selectedTrial:Int=-1, sample:BalanceSkin?=null){
        if(!runEnded && started) {
            analytics.finish(session,"restart",score)
            if(trying!=null)analytics.event("style_preview_end",difficulty,score)
        }
        trying=sample
        preview=false
        prefs.introduced=true
        runConfig=config;runBest=prefs.best(difficulty);runEnded=false;newBest=false;reward=null;recoveryShown=false;passesLogged=0
        trial=selectedTrial;paused=false;down=false;won=false;score=0;started=false
        game=BalancePhysicsFactory.create(difficulty,false,trial,0);frozen.value=game.snapshot().copy(previousBest=if(trial<0)runBest else 0)
        navigation.clear();navigation.add(Screen.HOME);navigation.add(Screen.PLAY);tilt.calibrate()
    }
    fun finishOnboarding(skipped:Boolean){
        if(navigation.last()!=Screen.ONBOARDING)return
        analytics.tutorial(if(skipped)"tutorial_skip" else "tutorial_complete",onboardingStep,onboardingReplay)
        prefs.introduced=true;onboardingPlaying=false
        if(onboardingReplay){onboardingReplay=false;navigation.removeAt(navigation.lastIndex)} else if(skipped){navigation.clear();navigation.add(Screen.HOME)} else start()
    }
    LaunchedEffect(current){
        analytics.screen(current.name.lowercase())
        if(current==Screen.ONBOARDING && !prefs.onboardingStarted){prefs.onboardingStarted=true;analytics.tutorial("tutorial_begin",0,false)}
    }
    fun home(){
        trying=null
        reward=null
        paused=false
        down=false
        won=false
        navigation.clear()
        navigation.add(Screen.HOME)
    }
    fun celebrate(label:String){if(runConfig.celebrations){reward=BalanceReward(++rewardId,label);if(vibration)haptic.celebrate();analytics.event("tower_celebration",difficulty,score)}}
    fun endRun(completed:Boolean,exit:Boolean=false){
        if(runEnded || !started)return
        runEnded=true
        prefs.completedRuns++
        reminders.played()
        analytics.finish(session,if(exit)"exit" else if(completed)"trial_complete" else "fall",score)
        if(trying!=null)analytics.event("style_preview_end",difficulty,score)
        newBest=trial<0 && score>runBest
        reward=null
        if(completed)celebrate("TRIAL COMPLETE")
        if(!completed && !exit)audio.fall(effects)
    }
    LaunchedEffect(game,down,won){
        if(down || won)analytics.runEvent("result_shown",session,score)
    }
    fun landed(newScore:Int,recovered:Boolean,hold:Float){
        if(newScore!=score){score=newScore
            if(score==1)analytics.runEvent("first_landing",session,score)
            if(vibration && !(runConfig.celebrations && (newScore%runConfig.milestoneEvery==0 || recovered && !recoveryShown)))haptic.clink(.45f)
            audio.land(effects,activeSkin,newScore);scope.launch{onLanding()};if(trial<0)prefs.record(difficulty,newScore)
            if(newScore>0 && newScore%runConfig.milestoneEvery==0)celebrate("$newScore LAYERS")
        }
        if(recovered && !recoveryShown){recoveryShown=true;celebrate("NICE SAVE")}
        val complete=when(trial){0->newScore>=5;1->hold>=3;2->recovered;3->newScore>=8;else->false}
        if(complete && !won){
            won=true
            if(trial==prefs.trialsComplete)prefs.trialsComplete=trial+1
            trialSelected=prefs.trialsComplete.coerceAtMost(3)
            endRun(true)
        }
    }
    val audioStatus=audio.state.lowercase()
    CompositionLocalProvider(LocalBalancePalette provides palette) {
    Box(Modifier.fillMaxSize().background(Sun).safeDrawingPadding().imePadding().semantics {testTagsAsResourceId=true;contentDescription="Stack. Music $audioStatus"}.testTag("balance_app")) {
        if(demoSession!=null)Row(Modifier.fillMaxWidth().height(40.dp).background(Ink).padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
            Utility("DEMO · SAMPLE DATA",color=Sun,size=10)
            PressSurface(Modifier.height(40.dp),"Exit demo",onClick={(context as? android.app.Activity)?.finish()}){Utility("EXIT",Modifier.align(Alignment.Center),color=Sun,size=11)}
        }
        SharedTransitionLayout(Modifier.padding(top=if(demoSession!=null)40.dp else 0.dp)) {
        CompositionLocalProvider(LocalBalanceShared provides this@SharedTransitionLayout) {
        NavDisplay(backStack=navigation,onBack={back()},modifier=Modifier.fillMaxSize(),
            transitionSpec={ (fadeIn(tween(130)) + slideInHorizontally(spring(.83f,650f)){it/5}) togetherWith (fadeOut(tween(90))+slideOutHorizontally(tween(160)){-it/8}) },
            popTransitionSpec={ (fadeIn(tween(100))+slideInHorizontally(spring(.85f,650f)){-it/6}) togetherWith (fadeOut(tween(100))+slideOutHorizontally(tween(150)){it/5}) },
            predictivePopTransitionSpec={ (fadeIn()+slideInHorizontally{-it/6}) togetherWith (fadeOut()+slideOutHorizontally{it/5}) },
            entryProvider={ screen -> NavEntry(screen) {
                when(screen){
                    Screen.ONBOARDING -> OnboardingScreen(onboardingStep,current==Screen.ONBOARDING && foreground,touch,
                        tilt={tilt.value},useTouch={touch=true;prefs.touch=true;analytics.event("tutorial_touch_selected",difficulty)},
                        onStep={next->if(next==onboardingStep+1){analytics.tutorial("tutorial_step_complete",onboardingStep,onboardingReplay);onboardingStep=next;prefs.onboardingStep=next;tilt.calibrate()}},
                        complete={finishOnboarding(false)},skip={finishOnboarding(true)},back={back()},
                        landed={if(vibration)haptic.clink(.55f)},playing={onboardingPlaying=it},balanceBits=prefs.onboardingBalance,saveBalance={prefs.onboardingBalance=it},
                        account=accountState,signIn={(context as? android.app.Activity)?.let{activity->scope.launch{account.signIn(activity)}}},useSaved={scope.launch{account.useSavedProfile()}},cancelSwitch={account.cancelSwitch()},username=own?.username,chooseUsername={go(Screen.PROFILE)},reviewAccess=if(demoSession==null)({go(Screen.REVIEW_ACCESS)}) else null)
                    Screen.REVIEW_ACCESS -> Page({back()}) {ReviewAccessScreen{code->back();openDemo(code)}}
                    Screen.ACCOUNT -> Page({account.cancelSwitch();back()},footer={
                        if(accountState.message.isNotBlank())Utility(accountState.message,Modifier.padding(vertical=12.dp),size=11)
                        when {
                            accountState.busy -> Utility("CONNECTING…",Modifier.padding(vertical=16.dp))
                            accountState.savedProfile -> {Action("USE SAVED PROFILE"){scope.launch{account.useSavedProfile()}};LinkRow("CANCEL"){account.cancelSwitch()}}
                            accountState.signedIn -> {LinkRow("SIGN OUT"){scope.launch{account.signOut()}};if(demoSession==null)LinkRow("DELETE ACCOUNT"){context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://stack-damercy.web.app/delete-account")))}}
                            accountState.configured -> {Action(if(accountState.demo)"USE DEMO ACCOUNT" else "CONTINUE WITH GOOGLE"){(context as? android.app.Activity)?.let{activity->scope.launch{account.signIn(activity)}}};LinkRow("KEEP PLAYING AS GUEST"){back()}}
                            else -> Action("KEEP PLAYING"){back()}
                        }
                    }) {
                        PosterFit(if(accountState.signedIn)"SAVED" else "YOUR GAME",color=Ink)
                        Spacer(Modifier.height(24.dp))
                        if(accountState.signedIn){AccountIdentityCard(accountState,own?.username);Spacer(Modifier.height(18.dp))}
                        Utility(if(accountState.demo)"LOCAL DEMO ACCOUNT" else if(accountState.signedIn)"CONNECTED WITH GOOGLE" else "Keep your scores when you switch phones.",size=11)
                        if(accountState.signedIn){Spacer(Modifier.height(12.dp));Utility(if(loadingSocial)"LOADING YOUR RECORDS…" else own?.let{"PLAYING AS @${it.username}"} ?: "YOU'RE SIGNED IN. CHOOSE A USERNAME TO COMPETE.",size=11);if(!loadingSocial && own==null)LinkRow("CHOOSE USERNAME"){go(Screen.PROFILE)}}
                        Spacer(Modifier.height(18.dp));TowerDrawing(decorativeFrame(),Modifier.fillMaxWidth().height(200.dp),decorative=true)
                        Utility(if(accountState.demo)"Sample identity and scores stay in this demo." else "Your Google name and email stay off the leaderboard. Choose a public username separately.",size=11)
                        Spacer(Modifier.height(16.dp));Utility("Guest play stays available. Signing out keeps device records here.",size=10)
                        Spacer(Modifier.weight(1f))
                    }
                    Screen.HOME -> HomeScreen(difficulty,prefs.best(difficulty),{go(Screen.SETTINGS)},{go(Screen.DIFFICULTY)},{analytics.event("play_tapped",difficulty);start()},{if(config.trials)go(Screen.TRIALS)},{go(Screen.TODAY)},config.trials){
                        if(homeOffer && !pack.owned){
                            Spacer(Modifier.height(12.dp))
                            Row(Modifier.fillMaxWidth().border(1.dp,Ink).background(Cream),verticalAlignment=Alignment.CenterVertically){
                                PressSurface(Modifier.weight(1f).height(64.dp),"Explore Style Pack",onClick={go(Screen.STYLE)}){Column(Modifier.align(Alignment.CenterStart).padding(start=12.dp)){Utility("Style Pack",size=12);Utility("THEMES + MUSIC · ${pack.price}",size=9)}}
                                PressSurface(Modifier.size(48.dp),"Dismiss Style Pack offer",onClick={homeOffer=false;analytics.event("style_offer_dismissed",difficulty)}){Utility("×",Modifier.align(Alignment.Center),size=24)}
                            }
                        }else if(pack.owned || config.styleDiscovery)LinkRow(if(pack.owned)"YOUR STYLE" else "THEMES + MUSIC"){go(Screen.STYLE)}
                    }
                    Screen.DIFFICULTY -> Page({back()}) {
                        PosterFit("DIFFICULTY",color=Ink);Spacer(Modifier.height(18.dp))
                        Difficulty.entries.forEach { mode ->
                            Rule();PressSurface(Modifier.fillMaxWidth().heightIn(min=116.dp),onClick={difficulty=mode;prefs.difficulty=mode}) {
                                Row(Modifier.fillMaxWidth().padding(vertical=14.dp),verticalAlignment=Alignment.CenterVertically){
                                    Selection(difficulty==mode);TowerDrawing(decorativeFrame(mode.ordinal),Modifier.width(100.dp).height(92.dp),decorative=true)
                                    Column(Modifier.weight(1f)){Poster(mode.title,color=Ink,size=32);Utility("${mode.label} · ${mode.description}",size=11)}
                                }
                            }
                        };Rule();Spacer(Modifier.weight(1f));Utility("Each mode has its own best.",size=11);Spacer(Modifier.height(12.dp));Action("PLAY ${difficulty.title}"){start()}
                    }
                    Screen.TRIALS -> Page({back()}) {
                        PosterFit("TRIALS",color=Ink);Spacer(Modifier.height(22.dp))
                        val names=listOf("FIRST FIVE","ROUND TWO","SAVE IT","MIX IT UP")
                        val details=listOf("Land five slabs","Balance your first disc","Recover a lean","Build a mixed tower")
                        names.forEachIndexed { i,name ->
                            val available=i<=prefs.trialsComplete || i==2
                            Rule();PressSurface(Modifier.fillMaxWidth().heightIn(min=88.dp).background(if(trialSelected==i)Cobalt else Sun),onClick={if(available)trialSelected=i}) {
                                Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)){Poster("0${i+1} / $name",color=if(trialSelected==i)Sun else Ink,size=24);Utility(details[i],color=if(trialSelected==i)Sun else Ink,size=11)}
                                    if(i<prefs.trialsComplete)Selection(true) else if(!available)Utility("Locked",size=10)
                                }
                            }
                        };Rule();Spacer(Modifier.weight(1f));Spacer(Modifier.height(14.dp));Action("START TRIAL"){start(trialSelected)}
                    }
                    Screen.PLAY -> PlayScreen(game,frozen,navigation.last()==Screen.PLAY && foreground,navigation.last()==Screen.PLAY && !paused && !down && !won && foreground && started,paused,down,won,trial,score,touch,
                        balance={ if(touch)game.setInput(it) },tickInput={if(!touch)game.setInput((tilt.value*(.6f+sensitivity*1.6f)).coerceIn(-1f,1f))},
                        drop={if(!down && !won && !paused){audio.interaction();if(!started)tilt.calibrate(); if(game.drop()){if(!started){prefs.introduced=true
                            if(prefs.firstPlayedAt==0L)prefs.firstPlayedAt=System.currentTimeMillis()
                            session.start(difficulty,trial,touch,trying!=null)
                            analytics.runEvent("tower_run_start",session,0)};started=true;audio.releasePiece(effects)}}},
                        frameChanged={frame ->
                            if(frame.passes>passesLogged){passesLogged=frame.passes;analytics.event("tower_free_pass",difficulty,frame.score);if(vibration)haptic.clink(.3f)}
                            landed(frame.score,frame.recovered,frame.holdSeconds);if(frame.down && !down){down=true;prefs.introduced=true;endRun(false)}},
                        pause={paused=true;reward=null},resume={tilt.calibrate();paused=false},reset={
                            if(down || won)analytics.runEvent("retry_tapped",session,score)
                            start(trial)
                        },home={prefs.introduced=true;home()},settings={go(Screen.SETTINGS)},
                        toggleMusic={music=if(music>0f)0f else .7f;prefs.music=music},musicOn=music>0f,
                        useTouch={touch=!touch;prefs.touch=touch;tilt.calibrate()},nextTrial={start((trial+1).coerceAtMost(prefs.trialsComplete).coerceAtMost(3))},style={go(Screen.STYLE)},record=newBest,best=runBest,hasTilt=tilt.available,
                        end={
                            if(started){paused=false;down=true;endRun(false,true)}
                            else {prefs.introduced=true;home()}
                        },sample=trying!=null,share={frame->
                            val style=activeSkin
                            val mode=difficulty
                            val layers=score
                            val challenge=trial
                            scope.launch {
                                try { shareTower(context,frame,style,mode,layers,challenge) }
                                catch(cancelled:CancellationException){throw cancelled}
                                catch(_:Exception){android.widget.Toast.makeText(context,"Couldn’t share this tower.",android.widget.Toast.LENGTH_SHORT).show()}
                            }
                        })
                    Screen.SETTINGS -> Page({back()},reviewAccess=if(demoSession==null)({go(Screen.REVIEW_ACCESS)}) else null) {
                        PosterFit("SETTINGS",color=Ink);Spacer(Modifier.height(15.dp))
                        SettingSlider("MUSIC",music,{music=it;prefs.music=it})
                        PressSurface(Modifier.align(Alignment.End).height(42.dp),onClick={go(Screen.MUSIC)}){Utility("SOUNDTRACK ›",Modifier.align(Alignment.Center))};Rule()
                        SettingSlider("EFFECTS",effects,{effects=it;prefs.effects=it});Rule()
                        SettingRow("HAPTICS"){Switch(vibration,"Haptics"){vibration=it;prefs.haptics=it}};Rule()
                        if(config.reminders)SettingRow("REMINDERS"){Switch(reminderOn,"Play reminders"){enabled->
                            if(enabled && !reminders.permitted())permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            else {reminderOn=enabled;reminders.enabled=enabled}
                        }};Rule()
                        SettingRow("CONTROLS"){
                            Row(Modifier.border(1.dp,Ink)) {listOf("TILT","TOUCH").forEachIndexed {i,label -> PressSurface(Modifier.width(70.dp).height(42.dp).background(if(touch==(i==1))Ink else Sun),onClick={touch=i==1 || !tilt.available;prefs.touch=touch}){Utility(label,Modifier.align(Alignment.Center),if(touch==(i==1))Sun else Ink)} } }
                        };Rule();Spacer(Modifier.height(12.dp));Utility("SENSITIVITY");BalanceSlider(sensitivity,"Tilt sensitivity"){sensitivity=it;prefs.sensitivity=it};Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Utility("GENTLE",size=9);Utility("SHARP",size=9)};Spacer(Modifier.height(12.dp));Rule()
                        if(pack.owned || config.styleDiscovery || config.offerSettings && config.payments && pack.ready){LinkRow("STYLE PACK"){go(Screen.STYLE)};Rule()}
                        if(accountState.configured || accountState.signedIn){LinkRow(if(accountState.demo)"DEMO ACCOUNT" else if(accountState.signedIn)"GOOGLE ACCOUNT" else "SAVE WITH GOOGLE"){go(Screen.ACCOUNT)};Rule()}
                        LinkRow("HOW TO PLAY"){onboardingReplay=true;onboardingStep=0;prefs.onboardingStep=0;prefs.onboardingBalance=0;analytics.event("tutorial_replay",difficulty);go(Screen.ONBOARDING)};Rule()
                        LinkRow("PRIVACY"){context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("https://stack-damercy.web.app/privacy")))};Rule()
                    }
                    Screen.MUSIC -> Page({back()},footer={
                        if(track>=3 && !pack.owned){Utility("15-second preview",Modifier.padding(top=14.dp),size=10);LinkRow("Style Pack"){go(Screen.STYLE)}}
                    }) {
                        PosterFit("MUSIC")
                        TowerDrawing(decorativeFrame(),Modifier.fillMaxWidth().height(125.dp),decorative=true)
                        Spacer(Modifier.height(28.dp))
                        val names=listOf("MIDNIGHT SIGNAL","SIDE B","NIGHT RUN") + if(pack.owned || config.styleDiscovery)listOf("AFTER HOURS","NEON TAPE","LAST LIGHT") else emptyList()
                        val details=listOf("96 BPM · DARK ANALOGUE","112 BPM · FUNK & KEYS","120 BPM · NEON ARCADE","108 BPM · WARM SYNTH","116 BPM · BRIGHT ARPS","124 BPM · LATE ELECTRO")
                        names.forEachIndexed {i,name -> Rule();PressSurface(Modifier.fillMaxWidth().height(86.dp),onClick={if(i>=3 && !pack.owned){if(track==i)preview=!preview else {track=i;preview=true};analytics.event("style_music_preview",difficulty)}else {if(track==i)preview=!preview else {track=i;prefs.track=i;preview=true};autoMusic=false;prefs.autoMusic=false}}){
                            Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically){
                                Canvas(Modifier.size(16.dp)){if(track==i)drawCircle(Vermilion,6.dp.toPx())};Utility("0${i+1}",Modifier.padding(horizontal=9.dp));Column(Modifier.weight(1f)){Poster(name,color=Ink,size=25);Utility(details[i],size=9)}
                                if(track==i && preview)GrooveWave(Modifier.padding(end=8.dp))
                                Poster(if(track==i && preview)"Ⅱ" else if(i>=3 && !pack.owned)"+" else "▶",color=Ink,size=23)
                            }
                        }};Rule()
                        SettingRow("AUTO BY DIFFICULTY"){Switch(autoMusic,"Auto soundtrack"){autoMusic=it;prefs.autoMusic=it}};Utility("You can choose your own groove.",size=10)
                    }
                    Screen.TODAY -> Page({back()}) {
                        var time by remember{mutableStateOf(competitionTimeLabel())}
                        LaunchedEffect(foreground){while(foreground){time=competitionTimeLabel();delay(60_000)}}
                        PosterFit("TODAY");Utility(time.date,Modifier.padding(top=14.dp),size=10)
                        Utility("Your best today",Modifier.padding(vertical=16.dp));Rule()
                        Difficulty.entries.forEach {mode ->SettingRow(mode.title){Utility("${prefs.today(mode)}",size=22)};Rule()}
                        if(config.friends){
                            Utility("Today’s leaders",Modifier.padding(vertical=16.dp))
                            Row(Modifier.fillMaxWidth().border(1.dp,Ink)){Difficulty.entries.forEach{mode->PressSurface(Modifier.weight(1f).height(44.dp).background(if(mode==boardMode)Ink else Sun),"Leaderboard ${mode.title}",onClick={boardMode=mode}){Utility(mode.label,Modifier.align(Alignment.Center),if(mode==boardMode)Sun else Ink,size=10)}}}
                            if(leadersLoading)Utility("LOADING…",Modifier.padding(vertical=16.dp),size=10)
                            else if(leadersError.isNotBlank()){Utility(leadersError,Modifier.padding(top=16.dp),size=10);LinkRow("RETRY"){refresh++}}
                            else if(leaders.isEmpty())Utility("No scores yet today.",Modifier.padding(vertical=20.dp),size=11)
                            else leaders.forEachIndexed{index,player->Row(Modifier.fillMaxWidth().heightIn(min=64.dp).testTag("daily_rank_${index+1}"),verticalAlignment=Alignment.CenterVertically){Utility("0${index+1}",Modifier.padding(end=16.dp),color=if(index==0)Vermilion else Ink,size=22);Utility("@${player.username}",Modifier.weight(1f),size=13);Utility("${player.score(boardMode,true)}",size=22)};Rule()}
                        }
                        if(own==null && config.friends) Utility("Choose a username to post a score.",Modifier.padding(top=12.dp),size=11)
                        Spacer(Modifier.height(12.dp));Utility(time.reset,size=10)
                        Spacer(Modifier.weight(1f));if(config.friends)Action("FRIENDS"){go(Screen.RIVALS)};LinkRow(if(own==null)"SET USERNAME" else "@${own!!.username}"){go(Screen.PROFILE)}
                    }
                    Screen.RIVALS -> Page({back()}) {
                        PosterFit("FRIENDS",color=Ink)
                        if(own!=null)LinkRow("SHARE @${own!!.username}"){
                            val share=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,"Stack with me. Find @${own!!.username} in Friends. https://play.google.com/store/apps/details?id=com.stackapp.stack")
                            context.startActivity(Intent.createChooser(share,"Invite a friend"))
                        } else LinkRow("SET USERNAME"){go(Screen.PROFILE)}
                        BasicTextField(query,{query=it.filter{c->c.isLetterOrDigit()||c=='_'}.take(20)},Modifier.fillMaxWidth().heightIn(min=56.dp).padding(vertical=14.dp).semantics{contentDescription="Search usernames"}.testTag("username_search"),singleLine=true,textStyle=TextStyle(fontFamily=UtilityFont,fontSize=18.sp,color=Ink),cursorBrush=SolidColor(Vermilion),decorationBox={inner->if(query.isBlank())Utility("FIND A FRIEND");inner()});Rule()
                        Row(Modifier.fillMaxWidth().padding(vertical=12.dp),horizontalArrangement=Arrangement.SpaceBetween){Utility("${difficulty.title} · BEST",size=10);Utility("YOU ${maxOf(prefs.best(difficulty),own?.score(difficulty)?:0)}",size=10)}
                        Row(Modifier.fillMaxWidth().border(1.dp,Ink)){Difficulty.entries.forEach{mode->PressSurface(Modifier.weight(1f).height(44.dp).background(if(mode==difficulty)Ink else Sun),"Compare ${mode.title}",onClick={difficulty=mode;prefs.difficulty=mode}){Utility(mode.label,Modifier.align(Alignment.Center),if(mode==difficulty)Sun else Ink,size=10)}}}
                        if(!social.available)Utility("Friends unavailable. Try later.",Modifier.padding(vertical=16.dp))
                        if(loadingSocial || searching)Utility("LOADING…",Modifier.padding(vertical=12.dp),size=10)
                        val error=if(query.length>=2)searchError else socialError
                        if(error.isNotBlank()){Utility(error,color=Vermilion);LinkRow("RETRY"){refresh++}}
                        val shown=(if(query.trim().length>=2)results else people.sortedWith(compareByDescending<Competitor>{it.score(difficulty)}.thenBy{usernameKey(it.username)})).filter{it.id!=own?.id}
                        if(shown.isEmpty() && !loadingSocial && !searching && social.available && error.isBlank())Utility(if(query.length>=2)"No players found." else "Search a username to add a friend.",Modifier.padding(vertical=22.dp))
                        shown.forEach{player->
                            Row(Modifier.fillMaxWidth().heightIn(min=88.dp),verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Utility("@${player.username}",size=15);Utility("${player.score(difficulty,true)} TODAY",size=9)}
                                Utility("${player.score(difficulty)}",Modifier.padding(horizontal=12.dp),size=20)
                                PressSurface(Modifier.size(64.dp,48.dp),if(player.id in followed)"Unfollow ${player.username}" else "Follow ${player.username}",onClick={if(player.id in followed)rivals.unfollow(player.id) else rivals.follow(player.id);followed=rivals.ids()}){Utility(if(player.id in followed)"SAVED" else "+ ADD",Modifier.align(Alignment.Center),size=10)}
                            };Rule()
                        }
                        Spacer(Modifier.weight(1f));LinkRow("REFRESH"){refresh++};Action("PLAY"){start()}
                    }
                    Screen.PROFILE -> Page({back()}) {
                        PosterFit("USERNAME",color=Ink)
                        if(accountState.configured && !accountState.signedIn)LinkRow("SAVE WITH GOOGLE"){go(Screen.ACCOUNT)}
                        Spacer(Modifier.height(28.dp));Utility("3–20 LETTERS, NUMBERS OR _",size=10)
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth().border(2.dp,Ink).background(Cream).padding(18.dp),verticalAlignment=Alignment.CenterVertically){
                            Utility("@",size=24,color=Cobalt);Spacer(Modifier.width(10.dp))
                            BasicTextField(displayName,{displayName=it.filter {c->c in 'A'..'Z'||c in 'a'..'z'||c in '0'..'9'||c=='_'}.take(20);profileError=""},Modifier.weight(1f).heightIn(min=32.dp).semantics{contentDescription="Your username"}.testTag("username_entry"),singleLine=true,textStyle=TextStyle(fontFamily=UtilityFont,fontSize=24.sp,color=Ink),cursorBrush=SolidColor(Vermilion),decorationBox={inner->if(displayName.isBlank())Utility("USERNAME",color=Ink.copy(alpha=.35f),size=24);inner()})
                        }
                        if(own==null){
                            val suggestions=remember{listOf("tilt_club","soft_landing","tower_ghost").map{"${it}_${kotlin.random.Random.nextInt(10,100)}"}}
                            Spacer(Modifier.height(14.dp));Utility("TRY ONE / AVAILABILITY CHECKED ON SAVE",size=9)
                            suggestions.forEach{suggestion->LinkRow("@$suggestion"){displayName=suggestion;profileError=""}}
                        }

                        Utility(profileError,Modifier.heightIn(min=32.dp),Vermilion);Utility("Your username and scores are public.",size=10);Spacer(Modifier.weight(1f));Action(if(profileBusy)"SAVING…" else "SAVE"){
                            if(!profileBusy)when {
                                !validUsername(displayName)->profileError="Use 3–20 letters, numbers or _."
                                !social.available->profileError="Connect to reserve your username."
                                else->{profileBusy=true;scope.launch{try{own=social.claim(displayName);saveName(displayName);refresh++;if(navigation.last()==Screen.PROFILE)back()}
                                    catch(cancelled:CancellationException){throw cancelled}
                    catch(error:Exception){profileError=if(error is NameUnavailable || generateSequence(error.cause){it.cause}.any{it is NameUnavailable})"Username taken." else "Couldn’t save. Retry."}
                                    finally{profileBusy=false}}}
                            }
                        };LinkRow("LATER"){back()}
                        if(own!=null) {
                            if(!confirmDelete)LinkRow("DELETE PROFILE"){confirmDelete=true}
                            else {Utility("Remove your public username and scores?",size=11,color=Vermilion)
                                LinkRow("DELETE"){if(!profileBusy){profileBusy=true;scope.launch{try{social.remove();own=null;displayName="";saveName("");confirmDelete=false;refresh++;if(navigation.last()==Screen.PROFILE)back()}catch(_:Exception){profileError="Couldn’t delete. Retry."}finally{profileBusy=false}}}}
                                LinkRow("CANCEL"){confirmDelete=false}
                            }
                        }
                    }
                    Screen.STYLE -> Page({back()},footer={
                        if(pack.message.isNotBlank())Utility(pack.message,Modifier.padding(vertical=10.dp),size=10)
                        if(!pack.owned && config.payments && config.verificationReady && pack.ready && pack.price.isNotBlank() && !pack.busy && !pack.pending)Action("Buy once · ${pack.price}"){analytics.event("style_purchase_started",difficulty,score);(context as? android.app.Activity)?.let{store.buy(it,config)}}
                        else if(!pack.owned && pack.message.isBlank())Utility(if(pack.busy)"Checking Google Play…" else "Buying is unavailable right now.",Modifier.padding(vertical=16.dp),size=10)
                    }) {
                        PosterFit("YOUR STYLE",color=Ink);Utility("Three looks. Three soundtracks. Mix them however you like.",Modifier.padding(vertical=12.dp),size=12)
                        if(!pack.owned){
                            Action("Try a round",outline=true){
                                analytics.event("style_preview_start",difficulty)
                                start(sample=previewSkin ?: BalanceSkin.NIGHT)
                            }
                            Utility("Free preview · No purchase required",Modifier.padding(vertical=8.dp),size=11)
                        }
                        listOf("After Hours","Neon Tape","Last Light").forEachIndexed { index,title ->
                            val id=index+3
                            val selected=previewTrack==id
                            PressSurface(Modifier.fillMaxWidth().height(48.dp),onClick={
                                preview=!selected || !preview
                                previewTrack=id
                                if(pack.owned){track=id;prefs.track=id;autoMusic=false;prefs.autoMusic=false}
                                analytics.event("style_music_preview",difficulty)
                            }){
                                Utility(title,Modifier.align(Alignment.CenterStart),size=13)
                                Utility(if(selected && preview)"Stop" else if(selected)"Selected" else "Listen",
                                    Modifier.align(Alignment.CenterEnd),size=11)
                            }
                        }
                        BalanceSkin.entries.forEach{choice->
                            Rule();PressSurface(Modifier.fillMaxWidth().height(130.dp),"Theme ${choice.title}",onClick={
                                previewSkin=choice
                                if(choice==BalanceSkin.GOLD || pack.owned){skin=choice;prefs.skin=choice}
                                else analytics.event("style_look_preview",difficulty,choice.ordinal)
                            }){
                                CompositionLocalProvider(LocalBalancePalette provides choice.palette){
                                    Row(Modifier.fillMaxSize().background(choice.palette.background).padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                                        Column(Modifier.weight(1f)){Poster(choice.title,color=choice.palette.ink,size=34);Utility(if(previewSkin==choice)"Selected" else if(choice==BalanceSkin.GOLD)"Free" else if(pack.owned)"Use theme" else "Try this look",color=choice.palette.ink,size=9)}
                                        TowerDrawing(decorativeFrame(),Modifier.width(130.dp).fillMaxHeight(),decorative=true)
                                    }
                                }
                            }
                        };Rule()
                        LinkRow("RESTORE PURCHASES"){store.restore()}
                        if(!pack.ready && !pack.owned)LinkRow("RETRY"){scope.launch{store.sync(config)}}
                    }
                    Screen.COUNTRY -> Page({back()}) {
                        PosterFit("COUNTRY",color=Ink);var search by remember {mutableStateOf("")}
                        BasicTextField(search,{search=it},Modifier.fillMaxWidth().padding(vertical=22.dp),singleLine=true,textStyle=TextStyle(fontFamily=UtilityFont,fontSize=18.sp,color=Ink),decorationBox={inner->if(search.isBlank())Utility("SEARCH");inner()});Rule()
                        val countries=remember {java.util.Locale.getISOCountries().map {it to java.util.Locale.Builder().setRegion(it).build().getDisplayCountry(java.util.Locale.ENGLISH)}.sortedBy{it.second}}
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())){countries.filter {it.second.contains(search,true)||it.first.equals(search,true)}.forEach {(code,name)->PressSurface(Modifier.fillMaxWidth().background(if(country==code)Cobalt else Sun).height(56.dp),onClick={country=code}){Utility(name.uppercase(),Modifier.align(Alignment.CenterStart).padding(10.dp),if(country==code)Sun else Ink)} }}
                        Spacer(Modifier.height(12.dp));Action("DONE"){saveCountry(country);back()}
                    }
                }
            } })
        }
        }
    }
    // Gameplay Back opens its pause state; other destinations keep NavDisplay's predictive motion.
    }
    if(current==Screen.PLAY && !paused && foreground)reward?.let{item->CompositionLocalProvider(LocalBalancePalette provides palette){RewardBurst(item,runConfig.celebrationMillis){if(reward?.id==item.id)reward=null}}}
    BackHandler(current==Screen.PLAY || current==Screen.ONBOARDING) { back() }
}
@Composable private fun Page(close:()->Unit, footer:@Composable ()->Unit={},reviewAccess:(()->Unit)?=null, content:@Composable ColumnScope.()->Unit) {
    val palette=LocalBalancePalette.current
    val Sun=palette.background;val Cobalt=palette.primary;val Vermilion=palette.accent;val Ink=palette.ink;val Cream=palette.paper
    BoxWithConstraints(Modifier.fillMaxSize().background(Sun)) {
        val wide=maxWidth>=650.dp
        val availableWidth=maxWidth
        Row(Modifier.fillMaxSize().padding(horizontal=if(wide)40.dp else 20.dp,vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(40.dp)) {
            if(wide)Column(Modifier.weight(1f).fillMaxHeight(),verticalArrangement=Arrangement.Center){PosterFit("STACK",color=Ink);TowerDrawing(decorativeFrame(),Modifier.fillMaxWidth().height(240.dp),decorative=true)}
            Column(Modifier.weight(1f).fillMaxHeight().widthIn(max=520.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){Utility("STACK",Modifier.testTag("brand_mark").then(if(reviewAccess!=null)Modifier.pointerInput(reviewAccess){detectTapGestures(onLongPress={reviewAccess()})} else Modifier),color=Ink,size=9);Symbol("Back",onClick=close)}
                BoxWithConstraints(Modifier.weight(1f)) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min=maxHeight),content=content)
                }
                footer()
            }
        }
    }
}
@Composable private fun SettingRow(label:String,content:@Composable ()->Unit){Row(Modifier.fillMaxWidth().heightIn(min=60.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){Utility(label);content()}}
@Composable private fun SettingSlider(label:String,value:Float,changed:(Float)->Unit){Spacer(Modifier.height(14.dp));Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Utility(label);Utility("${(value*100).toInt()}%")};BalanceSlider(value,label,changed)}
@Composable fun LinkRow(label:String,onClick:()->Unit){PressSurface(Modifier.fillMaxWidth().heightIn(min=56.dp),onClick=onClick){Row(Modifier.fillMaxWidth().align(Alignment.Center),horizontalArrangement=Arrangement.SpaceBetween){Utility(label);Utility("›",size=22)}}}
@Composable private fun Selection(selected:Boolean){
    val palette=LocalBalancePalette.current
    val Sun=palette.background;val Cobalt=palette.primary;val Vermilion=palette.accent;val Ink=palette.ink;val Cream=palette.paper
Box(Modifier.size(28.dp).then(if(selected)Modifier.background(Vermilion) else Modifier.border(1.5.dp,Ink)),contentAlignment=Alignment.Center){if(selected)Utility("✓",color=Cream,size=20)}}
private fun decorativeFrame(variant:Int=1):BalanceFrame {
    val beam=PiecePose(0f,0f,-.07f,3.4f,.28f,PieceKind.SLAB,1)
    return BalanceFrame(listOf(PiecePose(.05f,.45f,-.12f,1.5f,.5f,PieceKind.SLAB,0),PiecePose(-.98f,.59f,.08f,.78f,.78f,PieceKind.DISC,2),PiecePose(.85f,.92f,-.30f,1.3f,.5f,if(variant==2)PieceKind.WEDGE else PieceKind.SLAB,1)),beam,null,0,0f,false,false,false,0f)
}
@Composable private fun HomeScreen(difficulty:Difficulty,best:Int,settings:()->Unit,modes:()->Unit,play:()->Unit,trials:()->Unit,today:()->Unit,trialsEnabled:Boolean=true,style:@Composable ()->Unit={}) {
    val palette=LocalBalancePalette.current
    val Sun=palette.background;val Cobalt=palette.primary;val Vermilion=palette.accent;val Ink=palette.ink;val Cream=palette.paper
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal=20.dp,vertical=8.dp)) {
        val wide=maxWidth>=650.dp
        val availableWidth=maxWidth
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Utility("STACK",Modifier.testTag("brand_mark"),color=Ink,size=9);Symbol("Settings",onClick=settings)}
            if(wide)Row(Modifier.weight(1f).fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(50.dp)) {
                Column(Modifier.weight(1f)){PosterFit("STACK");Spacer(Modifier.height(8.dp));TowerDrawing(decorativeFrame(),Modifier.fillMaxWidth().height(240.dp),decorative=true)}
                Column(Modifier.weight(1f)){HomeActions(difficulty,best,modes,play,trials,today,trialsEnabled);style()}
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                    val headlineHeight=minOf(maxWidth,maxHeight*.47f)
                    var headlinePixels by remember { mutableIntStateOf(1) }
                    val headlineTarget=with(androidx.compose.ui.platform.LocalDensity.current){headlineHeight.toPx()}
                    Column(Modifier.fillMaxSize(),horizontalAlignment=Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(headlineHeight)) {
                            PosterFit("STACK",Modifier.onSizeChanged{headlinePixels=it.height}.graphicsLayer {scaleY=headlineTarget/headlinePixels.coerceAtLeast(1);transformOrigin=TransformOrigin(.5f,0f)})
                        }
                        Spacer(Modifier.height(8.dp))
                        TowerDrawing(decorativeFrame(),Modifier.fillMaxWidth().weight(1f),decorative=true)
                    }
                }
                HomeActions(difficulty,best,modes,play,trials,today,trialsEnabled);style()
            }
        }
    }
}
@Composable private fun HomeActions(difficulty:Difficulty,best:Int,modes:()->Unit,play:()->Unit,trials:()->Unit,today:()->Unit,trialsEnabled:Boolean){
    Utility("BEST $best · ${difficulty.title}",Modifier.fillMaxWidth(),align=TextAlign.Center);Spacer(Modifier.height(6.dp));PressSurface(Modifier.fillMaxWidth().height(48.dp),onClick=modes){Utility("${difficulty.title} / ${difficulty.label} ⌄",Modifier.align(Alignment.Center))};Action("PLAY",onClick=play);Spacer(Modifier.height(10.dp));Rule();Row(Modifier.fillMaxWidth()){if(trialsEnabled)PressSurface(Modifier.weight(1f).height(52.dp),onClick=trials){Utility("TRIALS",Modifier.align(Alignment.Center))};PressSurface(Modifier.weight(1f).height(52.dp),onClick=today){Utility("TODAY",Modifier.align(Alignment.Center))}}
}
@Composable private fun PlayScreen(game:BalancePhysics,frameState:MutableState<BalanceFrame>,visible:Boolean,running:Boolean,paused:Boolean,down:Boolean,won:Boolean,trial:Int,score:Int,touch:Boolean,balance:(Float)->Unit,tickInput:()->Unit,drop:()->Unit,frameChanged:(BalanceFrame)->Unit,pause:()->Unit,resume:()->Unit,reset:()->Unit,home:()->Unit,settings:()->Unit,toggleMusic:()->Unit,musicOn:Boolean,useTouch:()->Unit,nextTrial:()->Unit,style:()->Unit,record:Boolean=false,best:Int,hasTilt:Boolean,end:()->Unit,sample:Boolean,share:(BalanceFrame)->Unit) {
    val palette=LocalBalancePalette.current
    val Sun=palette.background;val Cobalt=palette.primary;val Vermilion=palette.accent;val Ink=palette.ink;val Cream=palette.paper
    val stable = remember(game) { mutableStateOf(frameState.value.copy(incoming=null)) }
    var lean by remember(game){mutableFloatStateOf(0f)}

    var hold by remember(game){mutableIntStateOf(0)}
    var passes by remember(game){mutableIntStateOf(0)}
    var showPass by remember(game){mutableStateOf(false)}
    val input by rememberUpdatedState(tickInput)
    val changed by rememberUpdatedState(frameChanged)
    LaunchedEffect(game,running,down,paused,visible) {
        if(!visible)return@LaunchedEffect
        if(down){
            if(game.snapshot().down){
                // Show the actual fall briefly. The retry button is already active.
                val start = withFrameNanos { it }
                var previous = start
                while(isActive && previous-start < 300_000_000L){
                    val now=withFrameNanos { it }
                    frameState.value=game.advance((now-previous)/1e9)
                    previous=now
                }
            }
            frameState.value=stable.value
            return@LaunchedEffect
        }
        if(!running)return@LaunchedEffect
        var last=withFrameNanos{it}
        var next=last+16_666_667L
        while(isActive){
            val now=withFrameNanos{it}
            if(now+500_000L<next)continue
            next+=16_666_667L;if(next<now)next=now+16_666_667L
            input()
            val dt = (now-last)/1e9
            Trace.beginSection("Balance.Physics")
            val raw=try { game.advance(dt) } finally { Trace.endSection() }
            last=now
            val load = if(raw.canDrop || raw.down)towerStrain(raw.pieces,frameState.value.pieces,dt.toFloat()) else frameState.value.strain
            val frame=raw.copy(strain=load,previousBest=if(trial<0)best else 0)
            if(!frame.down && frame.canDrop && (frame.score>stable.value.score || abs(load.amount)<.7f))
                stable.value=frame.copy(incoming=null)
            if(frame.down && abs(load.amount)>.55f) stable.value=stable.value.copy(strain=load)
            frameState.value=if(frame.down)stable.value else frame
            // Only coarse HUD changes recompose; the drawing reads the frame itself.
            val risk = if(abs(load.amount)>.52f && abs(load.amount)>abs(frame.lean)) load.amount.coerceIn(-1f,1f) else frame.lean
            val nextLean=(risk*25).toInt()/25f;if(nextLean!=lean)lean=nextLean
            hold=frame.holdSeconds.toInt()
            if(frame.passes>passes){passes=frame.passes;showPass=true}
            changed(frame)
        }
    }
    val latestDrop by rememberUpdatedState(drop)
    val steer by rememberUpdatedState(balance)
    BoxWithConstraints(Modifier.fillMaxSize().background(Sun).pointerInput(game,paused,down,won,touch){
        if(paused || down || won)return@pointerInput
        awaitEachGesture {
            val first = awaitFirstDown()
            var dragged = false
            var cancelled = false
            try {
                do {
                    val event = awaitPointerEvent()
                    val pointer = event.changes.firstOrNull { it.id==first.id } ?: break
                    if(pointer.isConsumed || event.changes.size>1)cancelled=true
                    val delta = pointer.position-first.position
                    if(delta.getDistance()>viewConfiguration.touchSlop)dragged=true
                    if(pointer.changedToUpIgnoreConsumed()){
                        if(!dragged && !cancelled && frameState.value.canDrop)latestDrop()
                        break
                    }
                    if(dragged && !cancelled && touch){
                        pointer.consume()
                        steer((delta.x/(size.width*.33f)).coerceIn(-1f,1f))
                    }
                } while(pointer.pressed)
            } finally { if(dragged && touch)steer(0f) }
        }
    }.testTag("game_surface").padding(horizontal=20.dp,vertical=8.dp)) {
        val wide=maxWidth>=650.dp
        val availableWidth=maxWidth
        val headline=when {
            paused -> "PAUSE"
            won -> "NICE."
            else -> "$score"
        }
        val target = nextTarget(score,best)
        val caption = when {
            trial>=0 -> "TRIAL 0${trial+1}"
            sample -> "Preview  ·  $score / $target"
            down -> "Next goal  ${nextTarget(score, best)}"
            paused -> layerLabel(score)
            else -> "Goal  $score / $target"
        }
        val boardHeight = maxHeight
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().semantics{contentDescription="Run: $score layers, ${when{down->"over";won->"complete";paused->"paused";else->"playing"}}"}.testTag("run_status"),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){Utility("STACK",Modifier.testTag("brand_mark"),color=Ink,size=9);Utility(if(showPass && !paused && !down && !won)"" else caption,size=13);Symbol(if(paused||down||won)"Close" else "Pause",onClick=if(down||won)home else if(paused)resume else pause)}
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if(wide)Row(Modifier.fillMaxSize(),verticalAlignment=Alignment.CenterVertically) {
                    Column(Modifier.weight(.9f).fillMaxHeight().padding(end=24.dp)) {
                        Poster(headline,size=if(boardHeight<480.dp)42 else 78)
                        Utility(if(paused)"" else if(down)"" else instruction(score,touch,trial,lean),Modifier.fillMaxWidth(),align=TextAlign.Center)
                        Spacer(Modifier.weight(1f))
                        if(!paused && !down && !won)ThumbControls(lean,touch,balance)
                        RunActions(paused,down,won,trial,hold,score,touch,resume,reset,home,toggleMusic,musicOn,settings,useTouch,nextTrial,style,record,best,hasTilt,end,sample,{share(stable.value)})
                    }
                    key(game){PlayCanvas(frameState,Modifier.weight(1.1f).fillMaxHeight(),paused,drop,won || down)}
                } else {
                    val header = minOf(availableWidth*.24f,boardHeight*.20f,94.dp)
                    Poster(headline,Modifier.align(Alignment.TopCenter),size=header.value.toInt().coerceAtLeast(16),align=TextAlign.Center)
                    val playing = !paused && !down && !won
                    if(playing) Utility(
                        instruction(score,touch,trial,lean),
                        Modifier.align(Alignment.TopCenter).padding(top=header+8.dp),
                        align=TextAlign.Center,size=15
                    )
                    key(game){
                        PlayCanvas(frameState,Modifier.fillMaxSize().padding(
                            top=header + if(playing)40.dp else 8.dp,
                            bottom=if(playing)98.dp else 0.dp
                        ),paused,drop,won || down)
                    }
                    if(playing)Box(Modifier.align(Alignment.BottomCenter)){ThumbControls(lean,touch,balance)}
                }
            }
            if(!wide)RunActions(paused,down,won,trial,hold,score,touch,resume,reset,home,toggleMusic,musicOn,settings,useTouch,nextTrial,style,record,best,hasTilt,end,sample,{share(stable.value)})
        }
        if(showPass && !paused && !down && !won)PassCue(Modifier.align(Alignment.TopCenter).padding(top=12.dp),passes){showPass=false}
    }
}
@Composable private fun PlayCanvas(frame:State<BalanceFrame>,modifier:Modifier,paused:Boolean,drop:()->Unit,complete:Boolean){
    // This small scope alone observes the 60 Hz frame, keeping navigation and text idle.
    Box(modifier.testTag("game_scene").semantics {
        contentDescription=if(complete)"Finished tower" else "Drop the next piece"
        if(!paused && !complete)onClick { if(frame.value.canDrop){drop();true}else false }
    }) {
        key(complete, complete && frame.value.down){
            TowerDrawing({if(complete)frame.value.copy(incoming=null) else frame.value},Modifier.fillMaxSize(),if(paused).17f else 1f)
        }
    }
}
@Composable private fun ThumbControls(lean:Float,touch:Boolean,balance:(Float)->Unit){
    Box(Modifier.fillMaxWidth().height(98.dp),contentAlignment=Alignment.Center){
        BalanceGauge(lean,Modifier.widthIn(max=260.dp).testTag("balance_control"),touch,balance)
    }
}
private fun instruction(score:Int,touch:Boolean,trial:Int,lean:Float)=when {
    trial==0->"Land five slabs"
    trial==1->"Keep the disc up for 3 seconds"
    trial==2->"Catch the lean"
    trial==3->"Build eight layers"
    score==0->"Tap to drop"
    abs(lean)>.9f->""
    abs(lean)>.26f->if(lean>0)"← A little left" else "A little right →"
    score<4 -> if(touch)"Drag to steady it" else "Tilt to steady it"
    else->""
}

@Composable
private fun RunActions(
    paused: Boolean, down: Boolean, won: Boolean, trial: Int, hold: Int, score: Int, touch: Boolean,
    resume: () -> Unit, reset: () -> Unit, home: () -> Unit, toggleMusic: () -> Unit,
    musicOn: Boolean, settings: () -> Unit, useTouch: () -> Unit, nextTrial: () -> Unit,
    style: () -> Unit, record: Boolean, best: Int, hasTilt: Boolean, end: () -> Unit,
    sample: Boolean, share: () -> Unit
) {
    // Remove old controls in the same frame as a restart. An outgoing button
    // must never cover the new board or intercept its first tap.
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            paused -> {
                Action("RESUME", onClick = resume)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Action("RESTART", Modifier.weight(1f), outline = true, onClick = reset)
                    Action("END RUN", Modifier.weight(1f), outline = true, onClick = end)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    RunLink(if (musicOn) "MUSIC ON" else "MUSIC OFF", toggleMusic)
                    RunLink("SETTINGS", settings)
                }
            }
            down -> {
                val summary = when {
                    trial >= 0 -> layerLabel(score)
                    record -> "New best"
                    else -> "Best $best"
                }
                Utility(summary, Modifier.fillMaxWidth(), size = 15, align = TextAlign.Center)
                Action("PLAY AGAIN", onClick = reset)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    RunLink("HOME", home)
                    if (sample) RunLink("Style Pack", style)
                    else if (score > 0 && trial < 0) RunLink("Share tower", share)
                }
            }
            won -> {
                Utility(if (trial == 3) "All four complete" else "Trial complete",
                    Modifier.fillMaxWidth(), align = TextAlign.Center)
                if (trial == 3) Action("PLAY AGAIN", onClick = reset)
                else Action("NEXT TRIAL", onClick = nextTrial)
                LinkRow("HOME", home)
            }
            else -> {
                if (trial == 1) Utility("${hold.coerceAtMost(3)} / 3 SEC", Modifier.fillMaxWidth(), align = TextAlign.Center)
                if (score == 0 && hasTilt) {
                    PressSurface(Modifier.fillMaxWidth().height(48.dp), onClick = useTouch) {
                        Utility(if (touch) "Use tilt" else "Use touch", Modifier.align(Alignment.Center))
                    }
                } else Spacer(Modifier.height(48.dp))
            }
        }
    }
}

@Composable
private fun RunLink(label: String, click: () -> Unit) {
    PressSurface(Modifier.height(48.dp).widthIn(min = 48.dp), onClick = click) {
        Utility(label, Modifier.align(Alignment.Center))
    }
}

private fun layerLabel(score:Int)="$score ${if(score==1)"LAYER" else "LAYERS"}"
