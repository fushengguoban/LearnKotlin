package com.example.testdome

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModelProvider
import com.example.testdome.SwitchState.*
import com.example.testdome.page.A2uiDemoPage
import com.example.testdome.page.BusStopA2uiPage
import com.example.testdome.page.CancelExceptionLabPage
import com.example.testdome.page.FlowPracticePage
import com.example.testdome.page.HomePage
import com.example.testdome.page.SecondPage
import com.example.testdome.page.StateInLabPage
import com.example.testdome.page.StateInLabViewModel
import com.example.testdome.page.TextPage
import com.example.testdome.smartMvi.AlcoholCheckRoute
import com.example.testdome.ui.bluetooth.BluetoothTerminalScreen
import com.example.testdome.ui.fuelgauge.FuelGaugeScreen
import com.example.testdome.ui.theme.TestDomeTheme
import com.example.testdome.viewModel.TextViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
//        savedInstanceState.putAll()
        setContent {
            TestDomeTheme {
//                BluetoothTerminalScreen()
//                A2uiDemoPage()
//                BusStopA2uiPage()
//                AlcoholCheckRoute()
//                SecondPage()
//                HomePage(
//                    onNavigateToSecond = {
//                        startActivity(Intent(this, SecondActivity::class.java))
//                    }
//                )
//                FlowPracticePage()
//                val stateInLabViewModel = ViewModelProvider(this)[StateInLabViewModel::class.java]
//                StateInLabPage(viewModel = stateInLabViewModel)

                val testViewModel = ViewModelProvider(this)[TextViewModel::class.java]
                TextPage(viewModel = testViewModel)
//                CancelExceptionLabPage()
            }
        }
    }
}


@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!", modifier = modifier
    )
}

@Composable
fun DottedLine(color: Color) {
    Canvas(modifier = Modifier.fillMaxSize()) {
        drawLine(
            color,
            Offset(0f, 11f),
            Offset(size.width, 11f),
            strokeWidth = 1f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(30f, 10f), 10f)
        )
    }
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    TestDomeTheme {
        Greeting("Android")
    }
}


@Preview
@Composable
fun ShowAnimation() {
    var state by remember { mutableStateOf(false) }
    Column {
        AnimatedVisibility(
            visible = state, enter = slideInVertically(
                initialOffsetY = { -1000 }, animationSpec = tween(durationMillis = 1200)
            )
        ) {
            Text(
                text = "这是一个普通的正文",
                fontWeight = FontWeight.W900,
                style = MaterialTheme.typography.headlineLarge
            )
        }
        Spacer(Modifier.padding(vertical = 50.dp))
        Button(onClick = { state = !state }) {
            Text(if (state) "隐藏" else "显示")
        }
    }
}


@Preview
@Composable
fun Demo() {
    var change by remember { mutableStateOf(false) }
    var flag by remember { mutableStateOf(false) }

    val buttonSize by animateDpAsState(targetValue = if (change) 32.dp else 24.dp)
    if (buttonSize == 32.dp) {
        change = false
    }
    Column {
        IconButton(onClick = {
            change = true
            flag = !flag
        }) {
            Icon(
                Icons.Rounded.Favorite,
                contentDescription = null,
                modifier = Modifier.size(buttonSize),
                tint = if (flag) Color.Red else Color.Gray
            )

        }
    }
}


sealed class SwitchState {
    object OPEN : SwitchState()
    object CLOSE : SwitchState()
}

@Composable
fun ShowUpdateTranstion() {
    var selectedState: SwitchState by remember { mutableStateOf(CLOSE) }
    val transition = updateTransition(selectedState, label = "switch_transition")
    val selectBarPadding by transition.animateDp(transitionSpec = { tween(1000) }, label = "") {
        when (it) {
            CLOSE -> 40.dp
            OPEN -> 0.dp
            else -> 0.dp
        }
    }
    val textAlpha by transition.animateFloat(transitionSpec = { tween(1000) }, label = "") {
        when (it) {
            CLOSE -> 1f
            OPEN -> 0f
            else -> 0f
        }
    }
    Box(
        modifier = Modifier
            .size(150.dp)
            .padding(8.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable {
                selectedState =
                    if (selectedState == SwitchState.OPEN) SwitchState.CLOSE else SwitchState.OPEN
            }
    ) {
        Image(
            painter = painterResource(id = R.drawable.icon_fail_net),
            contentDescription = "node_background",
            contentScale = ContentScale.FillBounds
        )
        Text(
            text = "点我",
            fontSize = 30.sp,
            fontWeight = FontWeight.W900,
            color = Color.White,
            modifier = Modifier
                .align(Alignment.Center)
                .alpha(textAlpha)
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(40.dp)
                .padding(top = selectBarPadding)
                .background(Color(0xFF5FB878))
        ) {
            Row(
                modifier = Modifier
                    .align(Alignment.Center)
                    .alpha(1 - textAlpha)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.icon_sign_in_success),
                    contentDescription = "star",
                    tint = Color.White
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = "已选择",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.W900,
                    color = Color.White
                )
            }
        }
    }
}