package com.danilkinkin.buckwheat.billbreakdown.di

import com.danilkinkin.buckwheat.billbreakdown.ocr.BillAiParser
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillCloudAiParser
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillGeminiVisionParser
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillHomaieVisionParser
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillImagePreprocessor
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillLocalAiParser
import com.danilkinkin.buckwheat.billbreakdown.ocr.BillVisionAiParser
import com.danilkinkin.buckwheat.billbreakdown.ocr.MlKitReceiptTextRecognizer
import com.danilkinkin.buckwheat.billbreakdown.ocr.ReceiptImagePreprocessor
import com.danilkinkin.buckwheat.billbreakdown.ocr.ReceiptTextRecognizer
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class LocalBillAi

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class CloudBillAi

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class GeminiBillAi

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class HomaieBillAi

@Module
@InstallIn(SingletonComponent::class)
abstract class BillModule {
    @Binds
    abstract fun bindReceiptTextRecognizer(impl: MlKitReceiptTextRecognizer): ReceiptTextRecognizer

    @Binds
    abstract fun bindReceiptImagePreprocessor(impl: BillImagePreprocessor): ReceiptImagePreprocessor

    @Binds
    @LocalBillAi
    abstract fun bindLocalBillAi(impl: BillLocalAiParser): BillAiParser

    @Binds
    @CloudBillAi
    abstract fun bindCloudBillAi(impl: BillCloudAiParser): BillAiParser

    @Binds
    @GeminiBillAi
    abstract fun bindGeminiVision(impl: BillGeminiVisionParser): BillVisionAiParser

    @Binds
    @HomaieBillAi
    abstract fun bindHomaieVision(impl: BillHomaieVisionParser): BillVisionAiParser
}
