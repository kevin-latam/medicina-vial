//
//  MedicinaVialApp.swift
//  medicina_vial
//
//  Created by Ricardo Bessil on 6/2/26.
//

import SwiftUI
import Shared

@main
struct MedicinaVialApp: App {
    init() {
        KoinModuleKt.doInitLogger()
        KoinModuleKt.doInitKoin()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
