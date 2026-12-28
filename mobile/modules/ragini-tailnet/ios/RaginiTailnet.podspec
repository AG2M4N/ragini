# Native half of the embedded-Tailscale module (the core is ../go/tailnet.go).
#
# Tailnet.xcframework is the Go core from ../go, built by ../build.sh. It is a
# build output and is not committed; run `../build.sh ios` before `pod install`.
Pod::Spec.new do |s|
  s.name           = 'RaginiTailnet'
  s.version        = '0.1.0'
  s.summary        = 'Embedded Tailscale node for the Ragini app'
  s.description    = 'Runs a Tailscale node inside the app and forwards the API to the clinic server through it.'
  s.license        = { :type => 'Proprietary' }
  s.author         = 'Ragini Diagnostic'
  s.homepage       = 'https://github.com/AG2M4N/ragini'
  s.platform       = :ios, '13.4'
  s.swift_version  = '5.4'
  s.source         = { :path => '.' }
  s.static_framework = true

  s.dependency 'ExpoModulesCore'

  s.pod_target_xcconfig = {
    'DEFINES_MODULE' => 'YES',
    'SWIFT_COMPILATION_MODE' => 'wholemodule'
  }

  s.source_files = '*.{h,m,swift}'
  s.vendored_frameworks = 'Tailnet.xcframework'

  # What the Go runtime and Tailscale need from the system.
  s.libraries  = 'resolv'
  s.frameworks = 'Security', 'CoreFoundation', 'SystemConfiguration'
end
