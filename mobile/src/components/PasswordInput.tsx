import { useState } from "react";
import {
  Pressable,
  StyleSheet,
  TextInput,
  View,
  type StyleProp,
  type TextInputProps,
  type ViewStyle,
} from "react-native";
import Svg, { Circle, Path } from "react-native-svg";

import { colors } from "@/theme";

type Props = TextInputProps & {
  /** Style applied to the inner TextInput (e.g. the screen's `input` style). */
  inputStyle?: StyleProp<ViewStyle>;
};

// Password field with a show/hide eye toggle. Drop-in for <TextInput secureTextEntry>.
export default function PasswordInput({ inputStyle, style, ...rest }: Props) {
  const [show, setShow] = useState(false);
  return (
    <View style={styles.wrap}>
      <TextInput
        {...rest}
        style={[inputStyle ?? style, styles.input]}
        secureTextEntry={!show}
        placeholderTextColor={rest.placeholderTextColor ?? colors.paperMute}
      />
      <Pressable
        onPress={() => setShow((s) => !s)}
        hitSlop={10}
        style={styles.toggle}
        accessibilityRole="button"
        accessibilityLabel={show ? "Hide password" : "Show password"}
      >
        {show ? <EyeOff /> : <Eye />}
      </Pressable>
    </View>
  );
}

function Eye() {
  return (
    <Svg width={18} height={18} viewBox="0 0 16 16" fill="none" stroke={colors.paperDim}
         strokeWidth={1.4} strokeLinecap="round" strokeLinejoin="round">
      <Path d="M1 8s2.5-5 7-5 7 5 7 5-2.5 5-7 5-7-5-7-5z" />
      <Circle cx={8} cy={8} r={2} />
    </Svg>
  );
}

function EyeOff() {
  return (
    <Svg width={18} height={18} viewBox="0 0 16 16" fill="none" stroke={colors.accent}
         strokeWidth={1.4} strokeLinecap="round" strokeLinejoin="round">
      <Path d="M6.5 3.2A6.7 6.7 0 0 1 8 3c4.5 0 7 5 7 5a12.4 12.4 0 0 1-2 2.6M3.4 4.5A12 12 0 0 0 1 8s2.5 5 7 5a6.7 6.7 0 0 0 2.8-.6" />
      <Path d="M1 1l14 14" />
    </Svg>
  );
}

const styles = StyleSheet.create({
  wrap: { position: "relative", justifyContent: "center" },
  input: { paddingRight: 44 },
  toggle: {
    position: "absolute",
    right: 12,
    height: "100%",
    justifyContent: "center",
  },
});
