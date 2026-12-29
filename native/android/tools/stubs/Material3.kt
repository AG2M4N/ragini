// STUB for tools/typecheck.sh: Material 3 is not cached on the Mac. Signatures follow
// material3 1.3.1 from memory; only what the app uses is here. If the check says
// a component is unresolved, look up its real signature and add it.
@file:OptIn(ExperimentalMaterial3Api::class)
package androidx.compose.material3
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
@RequiresOptIn annotation class ExperimentalMaterial3Api
@Composable fun Text(text:String,modifier:Modifier=Modifier,color:Color=Color.Unspecified,fontSize:TextUnit=TextUnit.Unspecified,fontStyle:FontStyle?=null,fontWeight:FontWeight?=null,fontFamily:FontFamily?=null,letterSpacing:TextUnit=TextUnit.Unspecified,textDecoration:TextDecoration?=null,textAlign:TextAlign?=null,lineHeight:TextUnit=TextUnit.Unspecified,overflow:TextOverflow=TextOverflow.Clip,softWrap:Boolean=true,maxLines:Int=Int.MAX_VALUE,minLines:Int=1,onTextLayout:((TextLayoutResult)->Unit)?=null,style:TextStyle=TextStyle.Default){}
@Composable fun Icon(painter:Painter,contentDescription:String?,modifier:Modifier=Modifier,tint:Color=Color.Unspecified){}
@Composable fun HorizontalDivider(modifier:Modifier=Modifier,thickness:Dp=1.dp,color:Color=Color.Unspecified){}
@Composable fun CircularProgressIndicator(modifier:Modifier=Modifier,color:Color=Color.Unspecified,strokeWidth:Dp=1.dp,trackColor:Color=Color.Unspecified,strokeCap:StrokeCap=StrokeCap.Round,gapSize:Dp=1.dp){}
class ColorScheme
class Typography(displayLarge:TextStyle=TextStyle.Default,displayMedium:TextStyle=TextStyle.Default,displaySmall:TextStyle=TextStyle.Default,headlineLarge:TextStyle=TextStyle.Default,headlineMedium:TextStyle=TextStyle.Default,headlineSmall:TextStyle=TextStyle.Default,titleLarge:TextStyle=TextStyle.Default,titleMedium:TextStyle=TextStyle.Default,titleSmall:TextStyle=TextStyle.Default,bodyLarge:TextStyle=TextStyle.Default,bodyMedium:TextStyle=TextStyle.Default,bodySmall:TextStyle=TextStyle.Default,labelLarge:TextStyle=TextStyle.Default,labelMedium:TextStyle=TextStyle.Default,labelSmall:TextStyle=TextStyle.Default)
class Shapes
private val u=Color.Unspecified
fun darkColorScheme(primary:Color=u,onPrimary:Color=u,primaryContainer:Color=u,onPrimaryContainer:Color=u,inversePrimary:Color=u,secondary:Color=u,onSecondary:Color=u,secondaryContainer:Color=u,onSecondaryContainer:Color=u,tertiary:Color=u,onTertiary:Color=u,tertiaryContainer:Color=u,onTertiaryContainer:Color=u,background:Color=u,onBackground:Color=u,surface:Color=u,onSurface:Color=u,surfaceVariant:Color=u,onSurfaceVariant:Color=u,surfaceTint:Color=u,inverseSurface:Color=u,inverseOnSurface:Color=u,error:Color=u,onError:Color=u,errorContainer:Color=u,onErrorContainer:Color=u,outline:Color=u,outlineVariant:Color=u,scrim:Color=u,surfaceBright:Color=u,surfaceContainer:Color=u,surfaceContainerHigh:Color=u,surfaceContainerHighest:Color=u,surfaceContainerLow:Color=u,surfaceContainerLowest:Color=u,surfaceDim:Color=u)=ColorScheme()
@Composable fun MaterialTheme(colorScheme:ColorScheme=ColorScheme(),shapes:Shapes=Shapes(),typography:Typography=Typography(),content:@Composable ()->Unit){content()}
@ExperimentalMaterial3Api class SheetState{ suspend fun show(){}; suspend fun hide(){} }
@ExperimentalMaterial3Api enum class SheetValue{Hidden}
@ExperimentalMaterial3Api class ModalBottomSheetProperties
@ExperimentalMaterial3Api object BottomSheetDefaults{ @Composable fun DragHandle(modifier:Modifier=Modifier,width:Dp=1.dp,height:Dp=1.dp,shape:Shape=RectangleShape,color:Color=u){} }
@ExperimentalMaterial3Api @Composable fun rememberModalBottomSheetState(skipPartiallyExpanded:Boolean=false,confirmValueChange:(SheetValue)->Boolean={true})=SheetState()
@ExperimentalMaterial3Api @Composable fun ModalBottomSheet(onDismissRequest:()->Unit,modifier:Modifier=Modifier,sheetState:SheetState=rememberModalBottomSheetState(),sheetMaxWidth:Dp=1.dp,shape:Shape=RectangleShape,containerColor:Color=u,contentColor:Color=u,tonalElevation:Dp=0.dp,scrimColor:Color=u,dragHandle:@Composable (()->Unit)?={},contentWindowInsets:@Composable ()->WindowInsets={WindowInsets(0)},properties:ModalBottomSheetProperties=ModalBottomSheetProperties(),content:@Composable ColumnScope.()->Unit){}
@Composable fun Text(text:AnnotatedString,modifier:Modifier=Modifier,color:Color=Color.Unspecified,fontSize:TextUnit=TextUnit.Unspecified,fontStyle:FontStyle?=null,fontWeight:FontWeight?=null,fontFamily:FontFamily?=null,letterSpacing:TextUnit=TextUnit.Unspecified,textDecoration:TextDecoration?=null,textAlign:TextAlign?=null,lineHeight:TextUnit=TextUnit.Unspecified,overflow:TextOverflow=TextOverflow.Clip,softWrap:Boolean=true,maxLines:Int=Int.MAX_VALUE,minLines:Int=1,style:TextStyle=TextStyle.Default){}
class SwitchColors
object SwitchDefaults{ @Composable fun colors(checkedThumbColor:Color=u,checkedTrackColor:Color=u,checkedBorderColor:Color=u,checkedIconColor:Color=u,uncheckedThumbColor:Color=u,uncheckedTrackColor:Color=u,uncheckedBorderColor:Color=u,uncheckedIconColor:Color=u,disabledCheckedThumbColor:Color=u,disabledCheckedTrackColor:Color=u,disabledCheckedBorderColor:Color=u,disabledCheckedIconColor:Color=u,disabledUncheckedThumbColor:Color=u,disabledUncheckedTrackColor:Color=u,disabledUncheckedBorderColor:Color=u,disabledUncheckedIconColor:Color=u):SwitchColors=SwitchColors() }
@Composable fun Switch(checked:Boolean,onCheckedChange:((Boolean)->Unit)?,modifier:Modifier=Modifier,thumbContent:(@Composable ()->Unit)?=null,enabled:Boolean=true,colors:SwitchColors=SwitchDefaults.colors(),interactionSource:androidx.compose.foundation.interaction.MutableInteractionSource?=null){}
// DatePicker: parameters the app does not use (colors, formatter, selectableDates, ...) are left out.
@ExperimentalMaterial3Api interface DatePickerState{ var selectedDateMillis:Long?; var displayedMonthMillis:Long }
@ExperimentalMaterial3Api @Composable fun rememberDatePickerState(initialSelectedDateMillis:Long?=null,initialDisplayedMonthMillis:Long?=initialSelectedDateMillis,yearRange:IntRange=1900..2100):DatePickerState=object:DatePickerState{ override var selectedDateMillis:Long?=null; override var displayedMonthMillis:Long=0 }
@ExperimentalMaterial3Api @Composable fun DatePickerDialog(onDismissRequest:()->Unit,confirmButton:@Composable ()->Unit,modifier:Modifier=Modifier,dismissButton:(@Composable ()->Unit)?=null,shape:Shape=RectangleShape,tonalElevation:Dp=0.dp,content:@Composable ColumnScope.()->Unit){}
@ExperimentalMaterial3Api @Composable fun DatePicker(state:DatePickerState,modifier:Modifier=Modifier,title:(@Composable ()->Unit)?=null,headline:(@Composable ()->Unit)?=null,showModeToggle:Boolean=true){}
